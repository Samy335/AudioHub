using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;

namespace AudioHub.Services;

/// <summary>
/// Lets the phone app control the PC volume mixer, and is the connection used for pairing.
/// Newline-delimited JSON over TCP port 5532, after the handshake described in <see cref="DeviceAuth"/>.
///
/// PC to phone, about 5 times per second:
///   {"type":"state","device":"Speakers","master":{"volume":0.5,"mute":false,"peak":0.1},
///    "apps":[{"id":"chrome","name":"Google Chrome","volume":1,"mute":false,"peak":0.2,"active":true}]}
///
/// Phone to PC:
///   {"cmd":"volume","id":"chrome","value":0.4}     (id "master" = main volume)
///   {"cmd":"mute","id":"chrome","value":true}
/// </summary>
public sealed class ControlServer : IDisposable
{
    public const int Port = 5532;

    private readonly TcpListener _listener;
    private readonly CancellationTokenSource _cts = new();
    private readonly MixerService _mixer = new();
    private readonly MediaControlService _media = new();
    private readonly DeviceAuth _auth;
    private readonly AppSettings _settings;
    private readonly DiscordRpcService _discord;
    private readonly Func<bool> _allowRemotePower;
    private readonly object _sessionsLock = new();
    private readonly List<(string DeviceId, CancellationTokenSource Cts)> _sessions = new();

    /// <summary>A paired phone connected (true) or left (false). The text names the phone.</summary>
    public event Action<string, bool>? ClientChanged;

    public ControlServer(DeviceAuth auth, AppSettings settings, DiscordRpcService discord, Func<bool>? allowRemotePower = null)
    {
        _auth = auth;
        _settings = settings;
        _discord = discord;
        _allowRemotePower = allowRemotePower ?? (() => true);
        _auth.DeviceForgotten += OnDeviceForgotten;
        _listener = new TcpListener(IPAddress.Any, Port);
        _listener.Start();
        _ = Task.Run(AcceptLoopAsync);
    }

    private void OnDeviceForgotten(string deviceId)
    {
        List<CancellationTokenSource> toCancel;
        lock (_sessionsLock)
        {
            toCancel = _sessions.Where(s => s.DeviceId == deviceId).Select(s => s.Cts).ToList();
        }
        foreach (var cts in toCancel)
        {
            try { cts.Cancel(); } catch { }
        }
    }

    private async Task AcceptLoopAsync()
    {
        var ct = _cts.Token;
        while (!ct.IsCancellationRequested)
        {
            TcpClient client;
            try
            {
                client = await _listener.AcceptTcpClientAsync(ct);
            }
            catch (OperationCanceledException) { break; }
            catch (ObjectDisposedException) { break; }
            catch (SocketException) { break; }

            _ = Task.Run(() => HandleClientAsync(client, ct));
        }
    }

    private sealed class ClientOptions
    {
        public volatile bool IncludeMeters = false;
        public volatile bool IncludeApps = false;
        public volatile bool IncludeMedia = false;
        public volatile bool IncludeDeck = false;
        public volatile bool IncludeDiscord = false;
        public volatile bool PcAppsSent = false;
        public volatile bool SendArt = true;
        public volatile int IntervalMs = 1500;
    }

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        string? label = null;
        CancellationTokenSource? sessionCts = null;
        (string DeviceId, CancellationTokenSource Cts)? sessionEntry = null;
        try
        {
            using (client)
            {
                client.NoDelay = true;
                try { client.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.KeepAlive, true); } catch { }
                var remote = (client.Client.RemoteEndPoint as IPEndPoint)?.Address.ToString() ?? "unknown";
                var stream = client.GetStream();

                // Only paired phones get any further. A pairing connection is finished once the phone is paired.
                var auth = await _auth.AuthenticateAsync(stream, remote, ct);
                if (!auth.Accepted || auth.JustPaired) return;

                sessionCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                sessionEntry = (auth.DeviceId, sessionCts);
                lock (_sessionsLock) _sessions.Add(sessionEntry.Value);
                var sessionToken = sessionCts.Token;

                label = $"{auth.DeviceName} · {remote}";
                ClientChanged?.Invoke(label, true);

                using var reader = new StreamReader(stream, Encoding.UTF8);
                using var wake = new SemaphoreSlim(0, 1);
                var opts = new ClientOptions();

                // Commands arrive on their own task; this loop only sends state, so writes never overlap.
                var commands = ReadCommandsAsync(reader, opts, wake, sessionToken);
                var lastArtHashesSent = new Dictionary<string, string>();
                var sentDeckIconIds = new HashSet<string>();

                while (!sessionToken.IsCancellationRequested && !commands.IsCompleted)
                {
                    var bytes = Encoding.UTF8.GetBytes(BuildState(lastArtHashesSent, sentDeckIconIds, opts) + "\n");
                    await stream.WriteAsync(bytes, sessionToken);
                    int delay = Math.Clamp(opts.IntervalMs, 200, 3000);
                    await wake.WaitAsync(delay, sessionToken);
                }
            }
        }
        catch (OperationCanceledException) { }
        catch (Exception ex) when (ex is IOException or SocketException or ObjectDisposedException)
        {
            // The phone left.
        }
        finally
        {
            if (sessionEntry != null)
            {
                lock (_sessionsLock) _sessions.Remove(sessionEntry.Value);
            }
            sessionCts?.Dispose();
            if (label != null) ClientChanged?.Invoke(label, false);
        }
    }

    private async Task ReadCommandsAsync(StreamReader reader, ClientOptions opts, SemaphoreSlim wake, CancellationToken ct)
    {
        try
        {
            while (!ct.IsCancellationRequested)
            {
                var line = await reader.ReadLineAsync(ct);
                if (line == null) break;
                Apply(line, opts);
                if (wake.CurrentCount == 0) wake.Release();
            }
        }
        catch (Exception ex) when (ex is IOException or SocketException or ObjectDisposedException or OperationCanceledException)
        {
        }
    }

    private void Apply(string line, ClientOptions opts)
    {
        try
        {
            using var doc = JsonDocument.Parse(line);
            var root = doc.RootElement;
            var command = root.GetProperty("cmd").GetString();

            switch (command)
            {
                case "config":
                    if (root.TryGetProperty("meters", out var mEl)) opts.IncludeMeters = mEl.GetBoolean();
                    if (root.TryGetProperty("apps", out var appsEl)) opts.IncludeApps = appsEl.GetBoolean();
                    if (root.TryGetProperty("media", out var medEl)) opts.IncludeMedia = medEl.GetBoolean();
                    if (root.TryGetProperty("deck", out var deckEl)) opts.IncludeDeck = deckEl.GetBoolean();
                    if (root.TryGetProperty("discord", out var discEl)) opts.IncludeDiscord = discEl.GetBoolean();
                    if (root.TryGetProperty("sendArt", out var aEl)) opts.SendArt = aEl.GetBoolean();
                    if (root.TryGetProperty("intervalMs", out var iEl)) opts.IntervalMs = Math.Clamp(iEl.GetInt32(), 200, 3000);
                    break;
                case "deck_run":
                {
                    var id = root.GetProperty("id").GetString() ?? "";
                    var btn = _settings.GetOrCreateDeckButtons().FirstOrDefault(b => b.Id == id);
                    if (btn != null) _ = Task.Run(() => StreamDeckService.Execute(btn));
                    break;
                }
                case "deck_add":
                {
                    var label = (root.GetProperty("label").GetString() ?? "").Trim();
                    var type = (root.GetProperty("type").GetString() ?? "hotkey").Trim().ToLowerInvariant();
                    var value = (root.GetProperty("value").GetString() ?? "").Trim();
                    var color = root.TryGetProperty("color", out var cEl) ? (cEl.GetString() ?? "green") : "green";
                    var category = root.TryGetProperty("category", out var catEl) ? (catEl.GetString() ?? "Custom") : "Custom";
                    if (label.Length > 0 && value.Length > 0)
                    {
                        var list = _settings.GetOrCreateDeckButtons();
                        list.Add(new DeckButton
                        {
                            Id = Guid.NewGuid().ToString("N")[..8],
                            Label = label.Length > 24 ? label[..24] : label,
                            Type = type is "hotkey" or "app" or "url" ? type : "hotkey",
                            Value = value,
                            Color = color,
                            Category = string.IsNullOrWhiteSpace(category) ? "Custom" : category
                        });
                        _settings.Save();
                    }
                    break;
                }
                case "deck_delete":
                {
                    var id = root.GetProperty("id").GetString() ?? "";
                    var list = _settings.GetOrCreateDeckButtons();
                    if (list.RemoveAll(b => b.Id == id) > 0) _settings.Save();
                    break;
                }
                case "discord":
                {
                    var action = root.GetProperty("action").GetString() ?? "";
                    if (action == "reconnect")
                    {
                        _ = _discord.ConnectRpcAsync();
                    }
                    else if (action == "set_hotkeys")
                    {
                        string? mute = root.TryGetProperty("mute", out var muteKeyEl) ? muteKeyEl.GetString() : null;
                        string? deafen = root.TryGetProperty("deafen", out var deafenKeyEl) ? deafenKeyEl.GetString() : null;
                        string? stream = root.TryGetProperty("stream", out var streamKeyEl) ? streamKeyEl.GetString() : null;
                        _discord.SetHotkeys(mute, deafen, stream);
                    }
                    else
                    {
                        _ = Task.Run(() => _discord.ExecuteAction(action));
                    }
                    break;
                }
                case "volume":
                    _mixer.SetVolume(root.GetProperty("id").GetString() ?? "", root.GetProperty("value").GetSingle());
                    break;
                case "mute":
                    _mixer.SetMute(root.GetProperty("id").GetString() ?? "", root.GetProperty("value").GetBoolean());
                    break;
                case "media":
                {
                    var action = root.GetProperty("action").GetString() ?? "";
                    string? sessionId = root.TryGetProperty("id", out var idEl) ? idEl.GetString() : null;
                    long? posMs = root.TryGetProperty("posMs", out var posEl) && posEl.ValueKind == JsonValueKind.Number
                        ? posEl.GetInt64()
                        : null;
                    _ = _media.ExecuteAsync(action, sessionId, posMs);
                    break;
                }
                case "power":
                {
                    if (!_allowRemotePower()) break;
                    var action = root.GetProperty("action").GetString() ?? "";
                    _ = Task.Run(() => PowerControlService.Execute(action));
                    break;
                }
                case "win_input":
                {
                    var action = root.TryGetProperty("action", out var waEl) ? (waEl.GetString() ?? "") : "";
                    var target = new WindowInputService.WindowTarget(
                        SessionId: root.TryGetProperty("id", out var widEl) ? (widEl.GetString() ?? "") : "",
                        App: root.TryGetProperty("app", out var wappEl) ? (wappEl.GetString() ?? "") : "",
                        AppId: root.TryGetProperty("appId", out var waidEl) ? (waidEl.GetString() ?? "") : "",
                        MixerId: root.TryGetProperty("mixerId", out var wmidEl) ? (wmidEl.GetString() ?? "") : "",
                        Title: root.TryGetProperty("title", out var wtEl) ? (wtEl.GetString() ?? "") : "",
                        Mode: root.TryGetProperty("mode", out var wmEl) ? (wmEl.GetString() ?? "window") : "window");

                    if (action == "key")
                    {
                        var key = root.TryGetProperty("key", out var kEl) ? (kEl.GetString() ?? "") : "";
                        _ = Task.Run(() => WindowInputService.SendWindowKey(target, key));
                    }
                    else if (action == "text")
                    {
                        var txt = root.TryGetProperty("text", out var txtEl) ? (txtEl.GetString() ?? "") : "";
                        _ = Task.Run(() => WindowInputService.SendWindowText(target, txt));
                    }
                    else if (action is "touch_click" or "touch_down" or "touch_move" or "touch_up" or "mouse_scroll")
                    {
                        double nx = root.TryGetProperty("nx", out var nxEl) ? nxEl.GetDouble() : 0.5;
                        double ny = root.TryGetProperty("ny", out var nyEl) ? nyEl.GetDouble() : 0.5;
                        string btn = root.TryGetProperty("button", out var bEl) ? (bEl.GetString() ?? "left") : "left";
                        int delta = root.TryGetProperty("delta", out var dEl) ? dEl.GetInt32() : 0;
                        if (action == "mouse_scroll" && !root.TryGetProperty("nx", out _))
                            _ = Task.Run(() => WindowInputService.SendTouchpadScroll(delta));
                        else
                            _ = Task.Run(() => WindowInputService.SendDirectTouch(target, action, nx, ny, btn, delta));
                    }
                    else if (action == "mouse_move")
                    {
                        int dx = root.TryGetProperty("dx", out var dxEl) ? dxEl.GetInt32() : 0;
                        int dy = root.TryGetProperty("dy", out var dyEl) ? dyEl.GetInt32() : 0;
                        _ = Task.Run(() => WindowInputService.SendTouchpadMove(dx, dy));
                    }
                    else if (action == "mouse_click")
                    {
                        string btn = root.TryGetProperty("button", out var bEl) ? (bEl.GetString() ?? "left") : "left";
                        _ = Task.Run(() => WindowInputService.SendTouchpadClick(btn));
                    }
                    break;
                }
            }
        }
        catch
        {
            // Ignore malformed or failing commands; the next state update shows what really happened.
        }
    }

    private string BuildState(Dictionary<string, string> lastArtHashesSent, HashSet<string> sentDeckIconIds, ClientOptions opts)
    {
        try
        {
            object? deckPayload = opts.IncludeDeck
                ? _settings.GetOrCreateDeckButtons().Select(b =>
                {
                    string? iconB64 = null;
                    if (b.Type == "app" && sentDeckIconIds.Add(b.Id))
                    {
                        iconB64 = StreamDeckService.GetAppIconBase64(b.Value);
                    }
                    return new
                    {
                        id = b.Id,
                        label = b.Label,
                        type = b.Type,
                        value = b.Value,
                        color = b.Color,
                        category = string.IsNullOrWhiteSpace(b.Category) ? "Custom" : b.Category,
                        icon = iconB64
                    };
                }).ToList()
                : null;

            // Send the installed PC Start Menu apps list ONCE per connection when the phone opens DECK.
            object? pcAppsPayload = null;
            if (opts.IncludeDeck && !opts.PcAppsSent)
            {
                opts.PcAppsSent = true;
                pcAppsPayload = StreamDeckService.GetInstalledApps()
                    .Select(a => new { name = a.Name, path = a.Path })
                    .ToList();
            }

            object? discordPayload = null;
            if (opts.IncludeDiscord)
            {
                var d = _discord.GetSnapshot();
                discordPayload = new
                {
                    rpcConnected = d.RpcConnected,
                    status = d.Status,
                    muted = d.Muted,
                    deafened = d.Deafened,
                    channel = d.ChannelName,
                    lastEvent = d.LastEvent,
                    muteHotkey = d.MuteHotkey,
                    deafenHotkey = d.DeafenHotkey,
                    streamHotkey = d.StreamHotkey,
                    members = d.Members.Select(m => new
                    {
                        id = m.Id,
                        name = m.Name,
                        mute = m.Mute || m.SelfMute,
                        deaf = m.Deaf || m.SelfDeaf
                    }).ToList()
                };
            }

            // Skip heavy COM/SMTC polling completely when the phone is on a tab that doesn't display them.
            if (!opts.IncludeApps && !opts.IncludeMedia)
            {
                return JsonSerializer.Serialize(new
                {
                    type = "state",
                    powerAllowed = _allowRemotePower(),
                    deckButtons = deckPayload,
                    pcApps = pcAppsPayload,
                    discord = discordPayload
                });
            }

            var s = _mixer.Snapshot(includePeaks: opts.IncludeMeters);

            object? mediaSessions = null;
            if (opts.IncludeMedia)
            {
                var sessions = _media.GetSnapshots();

                // Prune closed sessions from art-tracking map.
                var liveIds = new HashSet<string>(sessions.Select(m => m.SessionId));
                foreach (var k in lastArtHashesSent.Keys.Where(k => !liveIds.Contains(k)).ToList())
                    lastArtHashesSent.Remove(k);

                mediaSessions = sessions.Select(m =>
                {
                    string? artToSend = null;
                    if (opts.SendArt && !string.IsNullOrEmpty(m.ArtHash)
                        && (!lastArtHashesSent.TryGetValue(m.SessionId, out var prevHash) || prevHash != m.ArtHash))
                    {
                        artToSend = m.ArtBase64;
                        lastArtHashesSent[m.SessionId] = m.ArtHash;
                    }
                    return new
                    {
                        id = m.SessionId,
                        appId = m.AppId,
                        app = m.App,
                        emblem = m.Emblem,
                        mixerId = ResolveMediaMixerId(m, s.Apps),
                        title = m.Title,
                        artist = m.Artist,
                        playing = m.Playing,
                        posMs = m.PositionMs,
                        durMs = m.DurationMs,
                        canSeek = m.CanSeek,
                        artHash = opts.SendArt ? m.ArtHash : "",
                        art = artToSend
                    };
                }).ToList();
            }

            return JsonSerializer.Serialize(new
            {
                type = "state",
                device = s.Device,
                powerAllowed = _allowRemotePower(),
                master = new { volume = Round(s.MasterVolume), mute = s.MasterMute, peak = Round(s.MasterPeak) },
                mediaSessions,
                deckButtons = deckPayload,
                discord = discordPayload,
                apps = s.Apps.Select(a => new
                {
                    id = a.Id,
                    name = a.Name,
                    volume = Round(a.Volume),
                    mute = a.Mute,
                    peak = Round(a.Peak),
                    active = a.Active
                })
            });
        }
        catch (Exception ex)
        {
            return JsonSerializer.Serialize(new { type = "error", message = ex.Message });
        }
    }

    private static readonly string[] BrowserIds = { "chrome", "msedge", "firefox", "brave", "opera", "vivaldi", "arc", "waterfox" };

    /// <summary>Matches the active SMTC media session to its specific Windows Volume Mixer app ID.</summary>
    private static string ResolveMediaMixerId(MediaSnapshot media, IReadOnlyList<MixerApp> apps)
    {
        if (apps.Count == 0) return "";

        string rawId = (media.AppId ?? "").ToLowerInvariant();
        string cleanId = rawId;
        int bang = cleanId.LastIndexOf('!');
        if (bang >= 0 && bang + 1 < cleanId.Length) cleanId = cleanId[(bang + 1)..];
        int slash = cleanId.LastIndexOfAny(new[] { '\\', '/' });
        if (slash >= 0 && slash + 1 < cleanId.Length) cleanId = cleanId[(slash + 1)..];
        if (cleanId.EndsWith(".exe")) cleanId = cleanId[..^4];

        // 1. Direct match on process name / mixer id (e.g. "spotify", "chrome", "vlc", "msedge").
        var direct = apps.FirstOrDefault(a => a.Id == cleanId);
        if (direct != null) return direct.Id;

        // 2. Substring match against AUMID or app display name (handles Store/UWP AUMIDs like SpotifyAB.SpotifyMusic).
        var byAumid = apps.FirstOrDefault(a =>
            a.Id.Length >= 3 && (rawId.Contains(a.Id) || media.Emblem == a.Id || media.App.Contains(a.Id, StringComparison.OrdinalIgnoreCase)));
        if (byAumid != null) return byAumid.Id;

        // 3. Web media (YouTube, Netflix, Twitch, SoundCloud, etc.) running inside a browser: pick the active browser session.
        bool isWeb = media.Emblem is "youtube" or "netflix" or "twitch" or "soundcloud" or "chrome" or "browser";
        if (isWeb)
        {
            var activeBrowser = apps.FirstOrDefault(a => a.Active && BrowserIds.Contains(a.Id));
            if (activeBrowser != null) return activeBrowser.Id;
            var anyBrowser = apps.FirstOrDefault(a => BrowserIds.Contains(a.Id));
            if (anyBrowser != null) return anyBrowser.Id;
        }

        // 4. Fallback: if exactly one non-system app is currently playing audio, use it.
        var activeApps = apps.Where(a => a.Active && a.Id != "system-sounds").ToList();
        if (activeApps.Count == 1) return activeApps[0].Id;

        return "";
    }

    private static double Round(float value) => Math.Round(value, 3);

    public void Dispose()
    {
        _auth.DeviceForgotten -= OnDeviceForgotten;
        _cts.Cancel();
        try { _listener.Stop(); } catch { /* already stopped */ }
        _mixer.Dispose();
    }
}
