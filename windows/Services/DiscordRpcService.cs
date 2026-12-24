using System.Buffers.Binary;
using System.IO;
using System.IO.Pipes;
using System.Net.Http;
using System.Text;
using System.Text.Json;

namespace AudioHub.Services;

public sealed record DiscordVoiceMember(string Id, string Name, bool Mute, bool Deaf, bool SelfMute, bool SelfDeaf);

public sealed record DiscordSnapshot(
    bool RpcConnected,
    string Status,
    bool Muted,
    bool Deafened,
    string ChannelName,
    IReadOnlyList<DiscordVoiceMember> Members,
    string LastEvent,
    string MuteHotkey,
    string DeafenHotkey,
    string StreamHotkey);

/// <summary>
/// Controls Discord desktop on Windows:
/// 1) Always works immediately via global hotkeys (Mute: Ctrl+Shift+M, Deafen: Ctrl+Shift+D, Stream: configurable).
/// 2) Optionally connects to Discord's official local RPC named pipe (\\.\pipe\discord-ipc-0..9) using a
///    user-supplied Discord Application Client ID + Secret (same mechanism as Elgato Stream Deck) to provide
///    exact live Mute/Deafen state, Voice Channel name, live member roster, and Join/Leave alerts.
/// </summary>
public sealed class DiscordRpcService : IDisposable
{
    private readonly AppSettings _settings;
    private readonly object _lock = new();
    private readonly Dictionary<string, DiscordVoiceMember> _members = new();

    private NamedPipeClientStream? _pipe;
    private CancellationTokenSource? _cts;
    private string _status = "HOTKEY MODE (RPC NOT CONNECTED)";
    private bool _rpcConnected;
    private bool _muted;
    private bool _deafened;
    private string _channelId = "";
    private string _channelName = "";
    private string _lastEvent = "";
    private int _nonceCounter;

    public DiscordRpcService(AppSettings settings) => _settings = settings;

    public event Action? StateChanged;

    public DiscordSnapshot GetSnapshot()
    {
        lock (_lock)
        {
            return new DiscordSnapshot(
                _rpcConnected,
                _status,
                _muted,
                _deafened,
                _channelName,
                _members.Values.OrderBy(m => m.Name, StringComparer.OrdinalIgnoreCase).ToList(),
                _lastEvent,
                _settings.DiscordMuteHotkey,
                _settings.DiscordDeafenHotkey,
                _settings.DiscordStreamHotkey);
        }
    }

    public void StartIfConfigured()
    {
        if (!string.IsNullOrWhiteSpace(_settings.DiscordClientId)
            && !string.IsNullOrWhiteSpace(_settings.DiscordClientSecret))
        {
            _ = ConnectRpcAsync();
        }
    }

    public async Task ConnectRpcAsync()
    {
        DisconnectRpc();

        string clientId = _settings.DiscordClientId?.Trim() ?? "";
        string clientSecret = _settings.DiscordClientSecret?.Trim() ?? "";
        if (string.IsNullOrEmpty(clientId) || string.IsNullOrEmpty(clientSecret))
        {
            SetStatus(false, "ENTER DISCORD CLIENT ID & SECRET IN PC SETTINGS FOR VOICE ROSTER");
            return;
        }

        _cts = new CancellationTokenSource();
        var ct = _cts.Token;
        SetStatus(false, "CONNECTING TO DISCORD DESKTOP…");

        _ = Task.Run(() => RpcLoopAsync(clientId, clientSecret, ct), ct);
        await Task.CompletedTask;
    }

    public void DisconnectRpc()
    {
        _cts?.Cancel();
        _cts?.Dispose();
        _cts = null;
        try { _pipe?.Dispose(); } catch { }
        _pipe = null;
        lock (_lock)
        {
            _rpcConnected = false;
            _channelId = "";
            _channelName = "";
            _members.Clear();
            _status = "HOTKEY MODE (RPC NOT CONNECTED)";
        }
        StateChanged?.Invoke();
    }

    public void SetHotkeys(string? mute, string? deafen, string? stream)
    {
        bool changed = false;
        lock (_lock)
        {
            if (!string.IsNullOrWhiteSpace(mute))
            {
                var v = mute.Trim().ToUpperInvariant();
                if (_settings.DiscordMuteHotkey != v) { _settings.DiscordMuteHotkey = v; changed = true; }
            }
            if (!string.IsNullOrWhiteSpace(deafen))
            {
                var v = deafen.Trim().ToUpperInvariant();
                if (_settings.DiscordDeafenHotkey != v) { _settings.DiscordDeafenHotkey = v; changed = true; }
            }
            if (!string.IsNullOrWhiteSpace(stream))
            {
                var v = stream.Trim().ToUpperInvariant();
                if (_settings.DiscordStreamHotkey != v) { _settings.DiscordStreamHotkey = v; changed = true; }
            }
            if (changed) _settings.Save();
        }
        if (changed) StateChanged?.Invoke();
    }

    public void ExecuteAction(string action)
    {
        switch (action)
        {
            case "mute":
                if (_rpcConnected)
                {
                    bool next;
                    lock (_lock) next = !_muted;
                    _ = SendRpcCommandAsync("SET_VOICE_SETTINGS", new { mute = next });
                }
                else
                {
                    StreamDeckService.SendHotkeyCombo(_settings.DiscordMuteHotkey);
                }
                break;

            case "deafen":
                if (_rpcConnected)
                {
                    bool next;
                    lock (_lock) next = !_deafened;
                    _ = SendRpcCommandAsync("SET_VOICE_SETTINGS", new { deaf = next });
                }
                else
                {
                    StreamDeckService.SendHotkeyCombo(_settings.DiscordDeafenHotkey);
                }
                break;

            case "stream":
                // Discord RPC has no Go Live command; trigger user's configured Discord Go Live keybind.
                StreamDeckService.SendHotkeyCombo(_settings.DiscordStreamHotkey);
                break;
        }
    }

    // ------------------------------------------------------------------ Discord Local IPC Pipe

    private async Task RpcLoopAsync(string clientId, string clientSecret, CancellationToken ct)
    {
        try
        {
            var pipe = OpenDiscordPipe();
            if (pipe == null)
            {
                SetStatus(false, "DISCORD DESKTOP NOT RUNNING (HOTKEY MODE ACTIVE)");
                return;
            }
            _pipe = pipe;

            // 1. Handshake (opcode 0)
            await WriteFrameAsync(pipe, 0, JsonSerializer.Serialize(new { v = 1, client_id = clientId }), ct);
            var (op, readyPayload) = await ReadFrameAsync(pipe, ct);
            if (op != 1 || readyPayload == null)
            {
                SetStatus(false, "DISCORD HANDSHAKE FAILED");
                return;
            }

            // 2. Authenticate with saved token, or trigger Discord's built-in Authorize popup.
            string? accessToken = _settings.DiscordAccessToken;
            bool authed = false;
            if (!string.IsNullOrEmpty(accessToken))
            {
                await WriteFrameAsync(pipe, 1, BuildCmd("AUTHENTICATE", new { access_token = accessToken }), ct);
                var (_, authResp) = await ReadFrameAsync(pipe, ct);
                authed = authResp != null && !IsRpcError(authResp);
            }

            if (!authed)
            {
                SetStatus(false, "APPROVE AUDIO HUB IN DISCORD POPUP…");
                await WriteFrameAsync(pipe, 1, BuildCmd("AUTHORIZE", new
                {
                    client_id = clientId,
                    scopes = new[] { "rpc", "rpc.voice.read", "rpc.voice.write" }
                }), ct);

                var (_, codeResp) = await ReadFrameAsync(pipe, ct);
                string? code = ExtractCode(codeResp);
                if (string.IsNullOrEmpty(code))
                {
                    SetStatus(false, "DISCORD AUTHORIZATION CANCELLED");
                    return;
                }

                accessToken = await ExchangeCodeForTokenAsync(clientId, clientSecret, code, ct);
                if (string.IsNullOrEmpty(accessToken))
                {
                    SetStatus(false, "TOKEN EXCHANGE FAILED (CHECK CLIENT SECRET)");
                    return;
                }

                _settings.DiscordAccessToken = accessToken;
                _settings.Save();

                await WriteFrameAsync(pipe, 1, BuildCmd("AUTHENTICATE", new { access_token = accessToken }), ct);
                var (_, authResp2) = await ReadFrameAsync(pipe, ct);
                if (authResp2 == null || IsRpcError(authResp2))
                {
                    SetStatus(false, "DISCORD AUTHENTICATION FAILED");
                    return;
                }
            }

            SetStatus(true, "CONNECTED TO DISCORD");

            // 3. Subscribe to voice settings + channel selection and fetch initial state.
            await WriteFrameAsync(pipe, 1, BuildCmd("SUBSCRIBE", null, "VOICE_SETTINGS_UPDATE"), ct);
            await WriteFrameAsync(pipe, 1, BuildCmd("SUBSCRIBE", null, "VOICE_CHANNEL_SELECT"), ct);
            await WriteFrameAsync(pipe, 1, BuildCmd("GET_VOICE_SETTINGS", new { }), ct);
            await WriteFrameAsync(pipe, 1, BuildCmd("GET_SELECTED_VOICE_CHANNEL", new { }), ct);

            // 4. Event loop
            while (!ct.IsCancellationRequested && pipe.IsConnected)
            {
                var (frameOp, json) = await ReadFrameAsync(pipe, ct);
                if (frameOp == 2 || json == null) break; // Close
                if (frameOp == 3) // Ping -> Pong
                {
                    await WriteFrameAsync(pipe, 4, json, ct);
                    continue;
                }
                if (frameOp == 1) await HandleRpcMessageAsync(pipe, json, ct);
            }
        }
        catch (OperationCanceledException) { }
        catch
        {
            SetStatus(false, "DISCORD DISCONNECTED (HOTKEY MODE ACTIVE)");
        }
    }

    private async Task HandleRpcMessageAsync(NamedPipeClientStream pipe, string json, CancellationToken ct)
    {
        try
        {
            using var doc = JsonDocument.Parse(json);
            var root = doc.RootElement;
            string cmd = root.TryGetProperty("cmd", out var cEl) ? cEl.GetString() ?? "" : "";
            string evt = root.TryGetProperty("evt", out var eEl) && eEl.ValueKind == JsonValueKind.String ? eEl.GetString() ?? "" : "";
            if (!root.TryGetProperty("data", out var data) || data.ValueKind != JsonValueKind.Object) return;

            if (cmd is "GET_VOICE_SETTINGS" or "SET_VOICE_SETTINGS" || evt == "VOICE_SETTINGS_UPDATE")
            {
                lock (_lock)
                {
                    if (data.TryGetProperty("mute", out var m)) _muted = m.GetBoolean();
                    if (data.TryGetProperty("deaf", out var d)) _deafened = d.GetBoolean();
                }
                StateChanged?.Invoke();
                return;
            }

            if (evt == "VOICE_CHANNEL_SELECT")
            {
                string newChId = data.TryGetProperty("channel_id", out var chEl) && chEl.ValueKind == JsonValueKind.String
                    ? chEl.GetString() ?? ""
                    : "";
                await SwitchChannelSubscriptionAsync(pipe, newChId, ct);
                if (!string.IsNullOrEmpty(newChId))
                {
                    await WriteFrameAsync(pipe, 1, BuildCmd("GET_SELECTED_VOICE_CHANNEL", new { }), ct);
                }
                return;
            }

            if (cmd == "GET_SELECTED_VOICE_CHANNEL")
            {
                string chId = data.TryGetProperty("id", out var idEl) && idEl.ValueKind == JsonValueKind.String ? idEl.GetString() ?? "" : "";
                string chName = data.TryGetProperty("name", out var nameEl) && nameEl.ValueKind == JsonValueKind.String ? nameEl.GetString() ?? "" : "";

                await SwitchChannelSubscriptionAsync(pipe, chId, ct);

                lock (_lock)
                {
                    _channelId = chId;
                    _channelName = chName;
                    _members.Clear();
                    if (data.TryGetProperty("voice_states", out var vs) && vs.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var item in vs.EnumerateArray())
                        {
                            var member = ParseVoiceState(item);
                            if (member != null) _members[member.Id] = member;
                        }
                    }
                }
                StateChanged?.Invoke();
                return;
            }

            if (evt is "VOICE_STATE_CREATE" or "VOICE_STATE_UPDATE")
            {
                var member = ParseVoiceState(data);
                if (member != null)
                {
                    lock (_lock)
                    {
                        bool isNew = !_members.ContainsKey(member.Id);
                        _members[member.Id] = member;
                        if (evt == "VOICE_STATE_CREATE" || isNew)
                            _lastEvent = $"{member.Name} JOINED";
                    }
                    StateChanged?.Invoke();
                }
                return;
            }

            if (evt == "VOICE_STATE_DELETE")
            {
                var member = ParseVoiceState(data);
                if (member != null)
                {
                    lock (_lock)
                    {
                        _members.Remove(member.Id);
                        _lastEvent = $"{member.Name} LEFT";
                    }
                    StateChanged?.Invoke();
                }
            }
        }
        catch
        {
            // Ignore malformed Discord RPC event.
        }
    }

    private async Task SwitchChannelSubscriptionAsync(NamedPipeClientStream pipe, string newChannelId, CancellationToken ct)
    {
        string oldChannelId;
        lock (_lock)
        {
            oldChannelId = _channelId;
            if (oldChannelId == newChannelId) return;
            _channelId = newChannelId;
            if (string.IsNullOrEmpty(newChannelId))
            {
                _channelName = "";
                _members.Clear();
            }
        }

        if (!string.IsNullOrEmpty(oldChannelId))
        {
            var unsubArgs = new { channel_id = oldChannelId };
            await WriteFrameAsync(pipe, 1, BuildCmd("UNSUBSCRIBE", unsubArgs, "VOICE_STATE_CREATE"), ct);
            await WriteFrameAsync(pipe, 1, BuildCmd("UNSUBSCRIBE", unsubArgs, "VOICE_STATE_UPDATE"), ct);
            await WriteFrameAsync(pipe, 1, BuildCmd("UNSUBSCRIBE", unsubArgs, "VOICE_STATE_DELETE"), ct);
        }

        if (!string.IsNullOrEmpty(newChannelId))
        {
            var subArgs = new { channel_id = newChannelId };
            await WriteFrameAsync(pipe, 1, BuildCmd("SUBSCRIBE", subArgs, "VOICE_STATE_CREATE"), ct);
            await WriteFrameAsync(pipe, 1, BuildCmd("SUBSCRIBE", subArgs, "VOICE_STATE_UPDATE"), ct);
            await WriteFrameAsync(pipe, 1, BuildCmd("SUBSCRIBE", subArgs, "VOICE_STATE_DELETE"), ct);
        }

        StateChanged?.Invoke();
    }

    private static DiscordVoiceMember? ParseVoiceState(JsonElement item)
    {
        if (!item.TryGetProperty("user", out var user) || user.ValueKind != JsonValueKind.Object) return null;
        string id = user.TryGetProperty("id", out var idEl) ? idEl.GetString() ?? "" : "";
        if (string.IsNullOrEmpty(id)) return null;

        string name = "";
        if (item.TryGetProperty("nick", out var nickEl) && nickEl.ValueKind == JsonValueKind.String)
            name = nickEl.GetString() ?? "";
        if (string.IsNullOrWhiteSpace(name) && user.TryGetProperty("global_name", out var gEl) && gEl.ValueKind == JsonValueKind.String)
            name = gEl.GetString() ?? "";
        if (string.IsNullOrWhiteSpace(name) && user.TryGetProperty("username", out var uEl) && uEl.ValueKind == JsonValueKind.String)
            name = uEl.GetString() ?? "";
        if (string.IsNullOrWhiteSpace(name)) name = "User";

        bool mute = false, deaf = false, selfMute = false, selfDeaf = false;
        if (item.TryGetProperty("voice_state", out var vs) && vs.ValueKind == JsonValueKind.Object)
        {
            if (vs.TryGetProperty("mute", out var m)) mute = m.GetBoolean();
            if (vs.TryGetProperty("deaf", out var d)) deaf = d.GetBoolean();
            if (vs.TryGetProperty("self_mute", out var sm)) selfMute = sm.GetBoolean();
            if (vs.TryGetProperty("self_deaf", out var sd)) selfDeaf = sd.GetBoolean();
        }
        return new DiscordVoiceMember(id, name, mute, deaf, selfMute, selfDeaf);
    }

    private async Task SendRpcCommandAsync(string cmd, object args)
    {
        var pipe = _pipe;
        if (pipe == null || !pipe.IsConnected) return;
        try
        {
            await WriteFrameAsync(pipe, 1, BuildCmd(cmd, args), CancellationToken.None);
        }
        catch { }
    }

    private string BuildCmd(string cmd, object? args, string? evt = null)
    {
        string nonce = Interlocked.Increment(ref _nonceCounter).ToString();
        if (evt != null)
            return JsonSerializer.Serialize(new { cmd, args, evt, nonce });
        return JsonSerializer.Serialize(new { cmd, args, nonce });
    }

    private static NamedPipeClientStream? OpenDiscordPipe()
    {
        for (int i = 0; i < 10; i++)
        {
            try
            {
                var pipe = new NamedPipeClientStream(".", $"discord-ipc-{i}", PipeDirection.InOut, PipeOptions.Asynchronous);
                pipe.Connect(150);
                return pipe;
            }
            catch { }
        }
        return null;
    }

    private static async Task WriteFrameAsync(NamedPipeClientStream pipe, int opcode, string json, CancellationToken ct)
    {
        byte[] body = Encoding.UTF8.GetBytes(json);
        byte[] frame = new byte[8 + body.Length];
        BinaryPrimitives.WriteInt32LittleEndian(frame.AsSpan(0, 4), opcode);
        BinaryPrimitives.WriteInt32LittleEndian(frame.AsSpan(4, 4), body.Length);
        Buffer.BlockCopy(body, 0, frame, 8, body.Length);
        await pipe.WriteAsync(frame, ct);
        await pipe.FlushAsync(ct);
    }

    private static async Task<(int Op, string? Json)> ReadFrameAsync(NamedPipeClientStream pipe, CancellationToken ct)
    {
        var header = new byte[8];
        if (!await ReadExactAsync(pipe, header, ct)) return (-1, null);
        int op = BinaryPrimitives.ReadInt32LittleEndian(header.AsSpan(0, 4));
        int len = BinaryPrimitives.ReadInt32LittleEndian(header.AsSpan(4, 4));
        if (len <= 0 || len > 2 * 1024 * 1024) return (op, null);

        var body = new byte[len];
        if (!await ReadExactAsync(pipe, body, ct)) return (-1, null);
        return (op, Encoding.UTF8.GetString(body));
    }

    private static async Task<bool> ReadExactAsync(Stream stream, byte[] buf, CancellationToken ct)
    {
        int offset = 0;
        while (offset < buf.Length)
        {
            int n = await stream.ReadAsync(buf.AsMemory(offset), ct);
            if (n == 0) return false;
            offset += n;
        }
        return true;
    }

    private static bool IsRpcError(string json)
    {
        try
        {
            using var doc = JsonDocument.Parse(json);
            return doc.RootElement.TryGetProperty("evt", out var e) && e.GetString() == "ERROR";
        }
        catch { return true; }
    }

    private static string? ExtractCode(string? json)
    {
        if (string.IsNullOrEmpty(json)) return null;
        try
        {
            using var doc = JsonDocument.Parse(json);
            if (doc.RootElement.TryGetProperty("data", out var data)
                && data.TryGetProperty("code", out var code))
            {
                return code.GetString();
            }
        }
        catch { }
        return null;
    }

    private static async Task<string?> ExchangeCodeForTokenAsync(string clientId, string clientSecret, string code, CancellationToken ct)
    {
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };
            var content = new FormUrlEncodedContent(new Dictionary<string, string>
            {
                ["client_id"] = clientId,
                ["client_secret"] = clientSecret,
                ["grant_type"] = "authorization_code",
                ["code"] = code,
                ["redirect_uri"] = "http://127.0.0.1"
            });
            using var resp = await http.PostAsync("https://discord.com/api/oauth2/token", content, ct);
            if (!resp.IsSuccessStatusCode) return null;
            string body = await resp.Content.ReadAsStringAsync(ct);
            using var doc = JsonDocument.Parse(body);
            return doc.RootElement.TryGetProperty("access_token", out var tok) ? tok.GetString() : null;
        }
        catch { return null; }
    }

    private void SetStatus(bool connected, string status)
    {
        lock (_lock)
        {
            _rpcConnected = connected;
            _status = status;
        }
        StateChanged?.Invoke();
    }

    public void Dispose() => DisconnectRpc();
}
