using System.IO;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;

namespace AudioHub.Services;

/// <summary>A phone that was paired. The key is a secret both sides derived from the pairing code.</summary>
public sealed class TrustedDevice
{
    public string Id { get; set; } = "";   // 16 random bytes as hex, made by the phone
    public string Name { get; set; } = "";
    public string Key { get; set; } = "";  // 32 bytes, base64
}

public enum CodeState { None, Active, Expired, Locked }

public sealed record CodeInfo(CodeState State, string? Code, DateTime ExpiresUtc);

public sealed record AuthResult(bool Accepted, string DeviceName, bool JustPaired, string DeviceId = "", byte[]? SessionKey = null)
{
    public static readonly AuthResult Denied = new(false, "", false);
}

/// <summary>
/// Decides which phones may connect. A new phone has to be paired once with a one-time code that is shown on
/// this PC and typed on the phone; after that it is remembered and connects without a code.
///
/// Handshake at the start of every TCP connection (ports 5530 and 5532):
///   PC to phone   16-byte random nonce S
///   phone to PC   mode byte, then
///     mode 1 (known phone):  deviceId[16] mac[32]
///        mac = HMAC-SHA256(key, "BAH-AUTH" S deviceId)
///     mode 2 (pairing):      deviceId[16] nameLen[1] name[nameLen] C[16] mac[32]
///        mac = HMAC-SHA256(code, "BAH-PAIR" S C deviceId)      (code = the 6 digits as ASCII)
///        key = HMAC-SHA256(code, "BAH-KEY"  S C deviceId)      (both sides derive it; never sent)
///   PC to phone   result byte (1 accepted, 0 refused, 2 no valid code), and if accepted: nameLen[1] pcName[nameLen]
/// The code itself is never sent. A code works once, expires, and is locked after 5 wrong tries.
/// This keeps casual and unknown devices out. It does not defend against someone who can record the network
/// traffic while a phone is being paired.
/// </summary>
public sealed class DeviceAuth
{
    private const int MaxFailures = 5;
    private static readonly TimeSpan CodeLifetime = TimeSpan.FromMinutes(10);

    private readonly AppSettings _settings;
    private readonly object _lock = new();
    private string? _code;
    private DateTime _expires;
    private int _failures;
    private bool _locked;

    public DeviceAuth(AppSettings settings) => _settings = settings;

    /// <summary>The code, its state or the list of paired phones changed.</summary>
    public event Action? Changed;

    /// <summary>A phone was paired successfully (its name).</summary>
    public event Action<string>? Paired;

    /// <summary>A connection was refused (the sender's address).</summary>
    public event Action<string>? Refused;

    /// <summary>A paired device was forgotten (its hex device ID); active sessions for it should close.</summary>
    public event Action<string>? DeviceForgotten;

    // ------------------------------------------------------------------ code and devices

    public string GenerateCode()
    {
        string code;
        lock (_lock)
        {
            code = RandomNumberGenerator.GetInt32(0, 1_000_000).ToString("D6");
            _code = code;
            _expires = DateTime.UtcNow + CodeLifetime;
            _failures = 0;
            _locked = false;
        }
        Changed?.Invoke();
        return code;
    }

    public CodeInfo GetCode()
    {
        lock (_lock)
        {
            if (_locked) return new CodeInfo(CodeState.Locked, null, default);
            if (_code == null) return new CodeInfo(CodeState.None, null, default);
            if (DateTime.UtcNow > _expires) return new CodeInfo(CodeState.Expired, null, default);
            return new CodeInfo(CodeState.Active, _code, _expires);
        }
    }

    public IReadOnlyList<TrustedDevice> Devices
    {
        get
        {
            lock (_lock) return _settings.TrustedDevices.ToList();
        }
    }

    public void Forget(string id)
    {
        lock (_lock)
        {
            _settings.TrustedDevices.RemoveAll(d => d.Id == id);
            _settings.Save();
        }
        DeviceForgotten?.Invoke(id);
        Changed?.Invoke();
    }

    // ------------------------------------------------------------------ handshake

    /// <summary>Runs the handshake on a new connection. [remote] is only used for messages.</summary>
    public async Task<AuthResult> AuthenticateAsync(NetworkStream stream, string remote, CancellationToken ct)
    {
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct);
        timeout.CancelAfter(TimeSpan.FromSeconds(8)); // a silent connection must not hold a slot forever
        var token = timeout.Token;

        AuthResult result = AuthResult.Denied;
        try
        {
            var serverNonce = RandomNumberGenerator.GetBytes(16);
            await stream.WriteAsync(serverNonce, token);

            var mode = new byte[1];
            var deviceId = new byte[16];
            if (!await ReadExactAsync(stream, mode, token) || !await ReadExactAsync(stream, deviceId, token))
            {
                return AuthResult.Denied;
            }

            result = mode[0] switch
            {
                1 => await AuthenticateKnownAsync(stream, serverNonce, deviceId, token),
                2 => await PairAsync(stream, serverNonce, deviceId, token),
                _ => await RefuseAsync(stream, 0, token)
            };
        }
        catch (Exception ex) when (ex is OperationCanceledException or IOException or SocketException or ObjectDisposedException)
        {
            result = AuthResult.Denied;
        }

        if (!result.Accepted) Refused?.Invoke(remote);
        return result;
    }

    private async Task<AuthResult> AuthenticateKnownAsync(
        NetworkStream stream, byte[] serverNonce, byte[] deviceId, CancellationToken ct)
    {
        var mac = new byte[32];
        if (!await ReadExactAsync(stream, mac, ct)) return AuthResult.Denied;

        var id = Convert.ToHexString(deviceId);
        TrustedDevice? device;
        lock (_lock) device = _settings.TrustedDevices.FirstOrDefault(d => d.Id == id);
        if (device == null) return await RefuseAsync(stream, 0, ct);

        byte[] key;
        try { key = Convert.FromBase64String(device.Key); }
        catch (FormatException) { return await RefuseAsync(stream, 0, ct); }

        var expected = HMACSHA256.HashData(key, Concat(Ascii("BAH-AUTH"), serverNonce, deviceId));
        if (!CryptographicOperations.FixedTimeEquals(expected, mac)) return await RefuseAsync(stream, 0, ct);

        // Per-session 32-byte key for optional AES-256-GCM stream encryption (never sent over the wire).
        var sessionKey = HMACSHA256.HashData(key, Concat(Ascii("BAH-ENC"), serverNonce, deviceId));

        await ReplyAsync(stream, 1, Environment.MachineName, ct);
        return new AuthResult(true, device.Name, false, id, sessionKey);
    }

    private async Task<AuthResult> PairAsync(
        NetworkStream stream, byte[] serverNonce, byte[] deviceId, CancellationToken ct)
    {
        var nameLength = new byte[1];
        if (!await ReadExactAsync(stream, nameLength, ct) || nameLength[0] > 40) return await RefuseAsync(stream, 0, ct);

        var nameBytes = new byte[nameLength[0]];
        var clientNonce = new byte[16];
        var mac = new byte[32];
        if (!await ReadExactAsync(stream, nameBytes, ct)
            || !await ReadExactAsync(stream, clientNonce, ct)
            || !await ReadExactAsync(stream, mac, ct))
        {
            return AuthResult.Denied;
        }

        string? code;
        lock (_lock)
        {
            bool valid = _code != null && !_locked && DateTime.UtcNow <= _expires;
            code = valid ? _code : null;
        }
        if (code == null) return await RefuseAsync(stream, 2, ct);

        var codeBytes = Ascii(code);
        var expected = HMACSHA256.HashData(codeBytes, Concat(Ascii("BAH-PAIR"), serverNonce, clientNonce, deviceId));
        if (!CryptographicOperations.FixedTimeEquals(expected, mac))
        {
            bool nowLocked;
            lock (_lock)
            {
                _failures++;
                if (_failures >= MaxFailures)
                {
                    _locked = true;
                    _code = null;
                }
                nowLocked = _locked;
            }
            if (nowLocked) Changed?.Invoke();
            return await RefuseAsync(stream, 0, ct);
        }

        var key = HMACSHA256.HashData(codeBytes, Concat(Ascii("BAH-KEY"), serverNonce, clientNonce, deviceId));
        var id = Convert.ToHexString(deviceId);
        var name = CleanName(Encoding.UTF8.GetString(nameBytes));

        lock (_lock)
        {
            if (_code != code) return AuthResult.Denied; // someone else used this code a moment ago

            _settings.TrustedDevices.RemoveAll(d => d.Id == id);
            _settings.TrustedDevices.Add(new TrustedDevice { Id = id, Name = name, Key = Convert.ToBase64String(key) });
            _settings.Save();
            _code = null; // one-time: this code cannot be used again
            _failures = 0;
        }

        await ReplyAsync(stream, 1, Environment.MachineName, ct);
        Changed?.Invoke();
        Paired?.Invoke(name);
        return new AuthResult(true, name, true);
    }

    // ------------------------------------------------------------------ helpers

    private static async Task<AuthResult> RefuseAsync(NetworkStream stream, byte status, CancellationToken ct)
    {
        await ReplyAsync(stream, status, null, ct);
        return AuthResult.Denied;
    }

    private static async Task ReplyAsync(NetworkStream stream, byte status, string? name, CancellationToken ct)
    {
        byte[] reply;
        if (status == 1)
        {
            var nameBytes = Encoding.UTF8.GetBytes(name ?? "");
            if (nameBytes.Length > 60) nameBytes = nameBytes[..60];
            reply = Concat(new[] { status, (byte)nameBytes.Length }, nameBytes);
        }
        else
        {
            reply = new[] { status };
        }
        await stream.WriteAsync(reply, ct);
    }

    private static async Task<bool> ReadExactAsync(NetworkStream stream, byte[] buffer, CancellationToken ct)
    {
        int offset = 0;
        while (offset < buffer.Length)
        {
            int n = await stream.ReadAsync(buffer.AsMemory(offset), ct);
            if (n == 0) return false;
            offset += n;
        }
        return true;
    }

    private static byte[] Ascii(string text) => Encoding.ASCII.GetBytes(text);

    private static byte[] Concat(params byte[][] parts) => parts.SelectMany(p => p).ToArray();

    private static string CleanName(string name)
    {
        var cleaned = new string(name.Where(c => !char.IsControl(c)).ToArray()).Trim();
        if (cleaned.Length > 40) cleaned = cleaned[..40];
        return cleaned.Length == 0 ? "Phone" : cleaned;
    }
}
