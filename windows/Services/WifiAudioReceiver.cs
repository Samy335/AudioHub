using System.Buffers.Binary;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Threading.Channels;
using NAudio.CoreAudioApi;
using NAudio.Wave;
using NAudio.Wave.SampleProviders;

namespace AudioHub.Services;

public sealed record OutputDeviceInfo(string Id, string Name);

/// <summary>
/// Receives raw or AES-256-GCM encrypted PCM audio over TCP (port 5530) and plays it,
/// and also streams PC loopback audio back to paired phones (Wireless Headphones mode).
///
/// Every connection first goes through the pairing handshake (see <see cref="DeviceAuth"/>).
///
/// After the handshake (all little-endian):
///   Phone -> PC (12-byte header, then audio):
///     "BAH1" = phone audio (raw PCM)
///     "BAE1" = phone audio (AES-256-GCM framed PCM)
///     "BAM1" = phone microphone (raw PCM)
///     "BAM2" = phone microphone (AES-256-GCM framed PCM)
///     bytes 4-7   sample rate (int32)      e.g. 48000
///     bytes 8-9   channels (int16)         1 or 2
///     bytes 10-11 bits per sample (int16)  16
///
///   PC -> Phone (phone sends 4-byte magic, PC replies 12-byte header then audio):
///     "BAP1" = PC loopback audio (raw PCM)
///     "BAP2" = PC loopback audio (AES-256-GCM framed PCM)
/// </summary>
public sealed class WifiAudioReceiver : IDisposable
{
    public const int Port = 5530;

    private const uint MagicAudio = 0x31484142;      // 'B','A','H','1' (raw PCM audio)
    private const uint MagicAudioEnc = 0x31454142;   // 'B','A','E','1' (AES-256-GCM audio)
    private const uint MagicAudioCtr = 0x31434142;   // 'B','A','C','1' (fast AES-128-CTR audio)
    private const uint MagicMic = 0x314D4142;        // 'B','A','M','1' (raw PCM mic)
    private const uint MagicMicEnc = 0x324D4142;     // 'B','A','M','2' (AES-256-GCM mic)
    private const uint MagicMicCtr = 0x4D434142;     // 'B','A','C','M' (fast AES-128-CTR mic)
    private const uint MagicPcAudio = 0x31504142;    // 'B','A','P','1' (raw PCM PC->Phone)
    private const uint MagicPcAudioEnc = 0x32504142; // 'B','A','P','2' (AES-256-GCM PC->Phone)
    private const uint MagicPcAudioCtr = 0x50434142; // 'B','A','C','P' (fast AES-128-CTR PC->Phone)
    private const uint MagicVideo = 0x31564142;      // 'B','A','V','1' (live window/screen JPEG stream PC->Phone)

    private const string WaitingAudio = "Waiting for a device…";
    private const string WaitingMic = "Waiting for phone microphone…";

    private readonly DeviceAuth _auth;
    private readonly AppSettings _settings;
    private readonly DiscordRpcService _discord;
    private readonly Dictionary<string, List<string>> _peers = new();
    private readonly object _volumeLock = new();
    private readonly List<VolumeSampleProvider> _volumeProviders = new();
    private readonly object _sessionsLock = new();
    private readonly List<(string DeviceId, CancellationTokenSource Cts)> _sessions = new();

    private TcpListener? _listener;
    private DiscoveryResponder? _discovery;
    private ControlServer? _control;
    private CancellationTokenSource? _cts;
    private float _volume = 0.8f;

    public WifiAudioReceiver(DeviceAuth auth, AppSettings settings, DiscordRpcService discord)
    {
        _auth = auth;
        _settings = settings;
        _discord = discord;
        _auth.DeviceForgotten += OnDeviceForgotten;
    }

    public event Action<string>? StatusChanged;
    public event Action<float>? LevelChanged;
    public event Action<string>? MicStatusChanged;
    public event Action<float>? MicLevelChanged;
    public event Action<bool>? ListeningChanged;

    /// <summary>
    /// Which phones are connected over Wi-Fi. Kind is "audio", "mic", "mixer" or "pc-audio";
    /// the text lists the phones, or is null when none is connected.
    /// </summary>
    public event Action<string, string?>? ConnectionChanged;

    /// <summary>Output device (usually a virtual audio cable) that receives the phone microphone.</summary>
    public string? MicOutputDeviceId { get; set; }

    /// <summary>Buffering profile: "Low", "Balanced", or "Stable".</summary>
    public string LatencyMode { get; set; } = "Balanced";

    /// <summary>Whether paired phones are allowed to lock, sleep, or shut down this PC.</summary>
    public bool AllowRemotePower { get; set; } = true;

    public bool IsListening => _listener != null;

    public float Volume
    {
        get => _volume;
        set
        {
            _volume = Math.Clamp(value, 0f, 1f);
            lock (_volumeLock)
            {
                foreach (var provider in _volumeProviders) provider.Volume = _volume;
            }
        }
    }

    public static IEnumerable<string> GetLocalAddresses()
    {
        return NetworkInterface.GetAllNetworkInterfaces()
            .Where(n => n.OperationalStatus == OperationalStatus.Up
                        && n.NetworkInterfaceType != NetworkInterfaceType.Loopback)
            .SelectMany(n => n.GetIPProperties().UnicastAddresses)
            .Where(a => a.Address.AddressFamily == AddressFamily.InterNetwork)
            .Select(a => a.Address.ToString())
            .Distinct();
    }

    public static IReadOnlyList<OutputDeviceInfo> GetOutputDevices()
    {
        using var enumerator = new MMDeviceEnumerator();
        return enumerator.EnumerateAudioEndPoints(DataFlow.Render, DeviceState.Active)
            .Select(d => new OutputDeviceInfo(d.ID, d.FriendlyName))
            .ToList();
    }

    public void Start()
    {
        if (_listener != null) return;

        var listener = new TcpListener(IPAddress.Any, Port);
        listener.Start();

        _listener = listener;
        _cts = new CancellationTokenSource();
        var token = _cts.Token;

        // Optional: lets phones find this PC automatically. Audio still works if this fails.
        try { _discovery = new DiscoveryResponder(Port); }
        catch (SocketException) { _discovery = null; }

        // Optional: lets the phone app control this PC's volume mixer, media, deck, discord, power, and pair.
        try
        {
            _control = new ControlServer(_auth, _settings, _discord, () => AllowRemotePower);
            _control.ClientChanged += (label, on) => Track("mixer", label, on);
        }
        catch (SocketException) { _control = null; }

        ListeningChanged?.Invoke(true);
        StatusChanged?.Invoke(WaitingAudio);
        MicStatusChanged?.Invoke(WaitingMic);

        _ = Task.Run(() => AcceptLoopAsync(listener, token));
    }

    public void Stop()
    {
        if (_listener == null) return;

        _cts?.Cancel();
        try { _listener.Stop(); } catch { /* already stopped */ }
        _listener = null;
        _cts = null;
        _discovery?.Dispose();
        _discovery = null;
        _control?.Dispose();
        _control = null;

        lock (_peers) _peers.Clear();
        foreach (var kind in new[] { "audio", "mic", "mixer", "pc-audio" }) ConnectionChanged?.Invoke(kind, null);

        ListeningChanged?.Invoke(false);
    }

    public void Dispose()
    {
        _auth.DeviceForgotten -= OnDeviceForgotten;
        Stop();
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

    private void Track(string kind, string label, bool on)
    {
        string? text;
        lock (_peers)
        {
            if (!_peers.TryGetValue(kind, out var list)) _peers[kind] = list = new List<string>();
            if (on) list.Add(label); else list.Remove(label);
            text = list.Count == 0 ? null : string.Join(", ", list.Distinct());
        }
        ConnectionChanged?.Invoke(kind, text);
    }

    private async Task AcceptLoopAsync(TcpListener listener, CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            TcpClient client;
            try
            {
                client = await listener.AcceptTcpClientAsync(ct);
            }
            catch (OperationCanceledException) { break; }
            catch (ObjectDisposedException) { break; }
            catch (SocketException) { break; }

            // Every connection gets its own session so audio, mic, and PC-to-phone can run together.
            _ = Task.Run(() => HandleClientAsync(client, ct));
        }
    }

    private void Report(bool? mic, string text)
    {
        if (mic == true) MicStatusChanged?.Invoke(text);
        else StatusChanged?.Invoke(text);
    }

    private (int prebufferMs, int maxLatencyMs, int wasapiMs) GetLatencyProfile(bool mic)
    {
        return LatencyMode switch
        {
            "Low" => mic ? (30, 110, 20) : (45, 140, 30),
            "Stable" => mic ? (90, 280, 50) : (160, 420, 80),
            _ => mic ? (50, 180, 35) : (85, 250, 50) // Balanced
        };
    }

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        bool? isMic = null;
        string? trackKind = null;
        string trackLabel = "";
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

                // ---- Only paired phones get any further ----
                var auth = await _auth.AuthenticateAsync(stream, remote, ct);
                if (!auth.Accepted || auth.JustPaired) return;

                sessionCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                sessionEntry = (auth.DeviceId, sessionCts);
                lock (_sessionsLock) _sessions.Add(sessionEntry.Value);
                var sessionToken = sessionCts.Token;

                // ---- Read 4-byte magic first (PC->Phone uses 4 bytes; Phone->PC uses 12-byte header) ----
                var magicBytes = new byte[4];
                if (!await ReadExactAsync(stream, magicBytes, sessionToken)) return;
                uint magic = BitConverter.ToUInt32(magicBytes, 0);

                if (magic == MagicVideo)
                {
                    trackKind = "pc-audio";
                    trackLabel = $"{auth.DeviceName} · {remote} [VIDEO]";
                    Track(trackKind, trackLabel, true);
                    await WindowVideoStreamer.StreamAsync(stream, sessionToken);
                    return;
                }

                if (magic == MagicPcAudio || magic == MagicPcAudioEnc || magic == MagicPcAudioCtr)
                {
                    bool gcm = magic == MagicPcAudioEnc;
                    bool ctr = magic == MagicPcAudioCtr;
                    trackKind = "pc-audio";
                    trackLabel = $"{auth.DeviceName} · {remote}" + (ctr ? " [CTR]" : gcm ? " [GCM]" : "");
                    Track(trackKind, trackLabel, true);
                    await StreamPcAudioToPhoneAsync(stream, magicBytes, gcm, ctr, auth.SessionKey, sessionToken);
                    return;
                }

                if (magic != MagicAudio && magic != MagicAudioEnc && magic != MagicAudioCtr
                    && magic != MagicMic && magic != MagicMicEnc && magic != MagicMicCtr)
                {
                    StatusChanged?.Invoke($"Ignored an unknown sender at {remote}");
                    return;
                }

                bool encryptedGcm = magic == MagicAudioEnc || magic == MagicMicEnc;
                bool encryptedCtr = magic == MagicAudioCtr || magic == MagicMicCtr;
                bool mic = magic == MagicMic || magic == MagicMicEnc || magic == MagicMicCtr;
                isMic = mic;

                if ((encryptedGcm || encryptedCtr) && auth.SessionKey == null)
                {
                    Report(mic, "Encryption key unavailable for session.");
                    return;
                }

                // ---- Remaining 8 bytes of the 12-byte header ----
                var header = new byte[12];
                Buffer.BlockCopy(magicBytes, 0, header, 0, 4);
                if (!await ReadExactAsync(stream, header, 4, 8, sessionToken)) return;

                int rate = BitConverter.ToInt32(header, 4);
                int channels = BitConverter.ToInt16(header, 8);
                int bits = BitConverter.ToInt16(header, 10);

                if (bits != 16 || channels is < 1 or > 2 || rate is < 8000 or > 192000)
                {
                    Report(mic, $"Unsupported format from {remote} ({rate} Hz, {channels} ch, {bits}-bit)");
                    return;
                }

                var (prebufferMs, maxLatencyMs, wasapiMs) = GetLatencyProfile(mic);

                var format = new WaveFormat(rate, bits, channels);
                var buffer = new BufferedWaveProvider(format)
                {
                    BufferDuration = TimeSpan.FromMilliseconds(1000),
                    DiscardOnBufferOverflow = true,
                    ReadFully = true // play silence instead of stopping when the network stalls
                };

                ISampleProvider source = buffer.ToSampleProvider();
                if (channels == 1) source = new MonoToStereoSampleProvider(source);

                var volumeProvider = new VolumeSampleProvider(source) { Volume = mic ? 1.0f : _volume };

                using var output = CreateOutput(mic, wasapiMs, text => Report(mic, text));
                if (output == null) return;

                output.Init(volumeProvider.ToWaveProvider());
                if (!mic)
                {
                    lock (_volumeLock) _volumeProviders.Add(volumeProvider);
                }

                trackKind = mic ? "mic" : "audio";
                trackLabel = $"{auth.DeviceName} · {remote}" + (encryptedCtr ? " [CTR]" : encryptedGcm ? " [GCM]" : "");
                Track(trackKind, trackLabel, true);

                var encTag = encryptedCtr ? " · AES-128-CTR" : encryptedGcm ? " · AES-256-GCM" : "";
                Report(mic, $"{(mic ? "Microphone" : "Receiving")} from {remote} · {rate / 1000.0:0.#} kHz {(channels == 2 ? "stereo" : "mono")}{encTag}");

                // ---- Audio loop ----
                int blockAlign = format.BlockAlign;
                var data = new byte[65536 + blockAlign];
                byte[]? lenBuf = encryptedGcm ? new byte[4] : null;
                byte[]? cipherBuf = encryptedGcm ? new byte[65536 + StreamCrypto.TagSize] : null;
                byte[]? plainBuf = encryptedGcm ? new byte[65536] : null;
                using var gcmCrypto = encryptedGcm ? new StreamCrypto(auth.SessionKey!, 1, header) : null;
                using var ctrCrypto = encryptedCtr ? new AesCtrCipher(auth.SessionKey!, 1) : null;

                var trimScratch = new byte[16384];
                int carry = 0; // bytes of an incomplete frame left over from the previous read
                bool playing = false;
                var meterClock = Stopwatch.StartNew();
                float peak = 0;

                try
                {
                    while (!sessionToken.IsCancellationRequested)
                    {
                        int read;
                        if (gcmCrypto != null)
                        {
                            read = await gcmCrypto.ReadDecryptedFrameAsync(stream, lenBuf!, cipherBuf!, plainBuf!, sessionToken);
                            if (read == 0) break;
                            Buffer.BlockCopy(plainBuf!, 0, data, carry, read);
                        }
                        else
                        {
                            read = await stream.ReadAsync(data.AsMemory(carry, 16384), sessionToken);
                            if (read == 0) break; // sender closed the connection
                            ctrCrypto?.TransformInPlace(data, carry, read);
                        }

                        int total = carry + read;
                        int usable = total - (total % blockAlign);
                        if (usable > 0)
                        {
                            buffer.AddSamples(data, 0, usable);
                            peak = Math.Max(peak, PeakOf(data, usable));
                        }

                        carry = total - usable;
                        if (carry > 0) Buffer.BlockCopy(data, usable, data, 0, carry);

                        if (!playing && buffer.BufferedDuration.TotalMilliseconds >= prebufferMs)
                        {
                            output.Play();
                            playing = true;
                        }
                        else if (playing && buffer.BufferedDuration.TotalMilliseconds > maxLatencyMs)
                        {
                            // Smoothly trim only excess buffered audio down to prebufferMs instead of clearing to 0 ms.
                            int targetBytes = (int)(format.AverageBytesPerSecond * (prebufferMs / 1000.0));
                            int excess = buffer.BufferedBytes - targetBytes;
                            excess -= excess % blockAlign;
                            while (excess > 0)
                            {
                                int drop = Math.Min(excess, trimScratch.Length - (trimScratch.Length % blockAlign));
                                int actuallyRead = buffer.Read(trimScratch, 0, drop);
                                if (actuallyRead <= 0) break;
                                excess -= actuallyRead;
                            }
                        }

                        if (meterClock.ElapsedMilliseconds >= 50)
                        {
                            if (mic) MicLevelChanged?.Invoke(peak); else LevelChanged?.Invoke(peak);
                            peak = 0;
                            meterClock.Restart();
                        }
                    }
                }
                finally
                {
                    if (!mic)
                    {
                        lock (_volumeLock) _volumeProviders.Remove(volumeProvider);
                    }
                    try { output.Stop(); } catch { /* device may already be gone */ }
                }
            }
        }
        catch (OperationCanceledException) { }
        catch (Exception ex) when (ex is IOException or SocketException or ObjectDisposedException or CryptographicException)
        {
            // Sender went away or closed mid-stream.
        }
        catch (Exception ex)
        {
            Report(isMic, "Error: " + ex.Message);
        }
        finally
        {
            if (sessionEntry != null)
            {
                lock (_sessionsLock) _sessions.Remove(sessionEntry.Value);
            }
            sessionCts?.Dispose();

            if (trackKind != null) Track(trackKind, trackLabel, false);

            if (!ct.IsCancellationRequested)
            {
                if (isMic == true)
                {
                    MicLevelChanged?.Invoke(0);
                    MicStatusChanged?.Invoke(WaitingMic);
                }
                else if (isMic == false)
                {
                    LevelChanged?.Invoke(0);
                    StatusChanged?.Invoke(WaitingAudio);
                }
            }
        }
    }

    /// <summary>
    /// Captures Windows default playback audio via WASAPI loopback and streams 16-bit PCM to the phone.
    /// </summary>
    private static async Task StreamPcAudioToPhoneAsync(
        NetworkStream stream, byte[] magicBytes, bool encryptedGcm, bool encryptedCtr, byte[]? sessionKey, CancellationToken ct)
    {
        if ((encryptedGcm || encryptedCtr) && sessionKey == null) return;

        using var capture = new WasapiLoopbackCapture();
        var srcFormat = capture.WaveFormat;
        int sampleRate = srcFormat.SampleRate;
        int channels = Math.Clamp(srcFormat.Channels, 1, 2);

        // Send 12-byte format header to the phone: [magic(4)][rate(4)][channels(2)][bits(2)]
        var header = new byte[12];
        Buffer.BlockCopy(magicBytes, 0, header, 0, 4);
        BinaryPrimitives.WriteInt32LittleEndian(header.AsSpan(4, 4), sampleRate);
        BinaryPrimitives.WriteInt16LittleEndian(header.AsSpan(8, 2), (short)channels);
        BinaryPrimitives.WriteInt16LittleEndian(header.AsSpan(10, 2), 16);
        await stream.WriteAsync(header, ct);

        using var gcmCrypto = encryptedGcm ? new StreamCrypto(sessionKey!, 2, header) : null;
        using var ctrCrypto = encryptedCtr ? new AesCtrCipher(sessionKey!, 2) : null;

        var queue = Channel.CreateBounded<byte[]>(new BoundedChannelOptions(12)
        {
            SingleReader = true,
            SingleWriter = true,
            FullMode = BoundedChannelFullMode.DropOldest
        });

        capture.DataAvailable += (_, e) =>
        {
            if (e.BytesRecorded <= 0) return;
            var pcm16 = ConvertLoopbackToPcm16(e.Buffer, e.BytesRecorded, srcFormat, channels);
            if (pcm16.Length > 0) queue.Writer.TryWrite(pcm16);
        };
        capture.RecordingStopped += (_, _) => queue.Writer.TryComplete();

        capture.StartRecording();
        try
        {
            var packetBuf = new byte[65536 + StreamCrypto.TagSize + 4];
            await foreach (var pcm in queue.Reader.ReadAllAsync(ct))
            {
                if (gcmCrypto != null)
                {
                    if (pcm.Length + StreamCrypto.TagSize + 4 > packetBuf.Length)
                        packetBuf = new byte[pcm.Length + StreamCrypto.TagSize + 4];
                    int packetLen = gcmCrypto.EncryptFrame(pcm, packetBuf);
                    await stream.WriteAsync(packetBuf.AsMemory(0, packetLen), ct);
                }
                else if (ctrCrypto != null)
                {
                    ctrCrypto.TransformInPlace(pcm, 0, pcm.Length);
                    await stream.WriteAsync(pcm, ct);
                }
                else
                {
                    await stream.WriteAsync(pcm, ct);
                }
            }
        }
        finally
        {
            try { capture.StopRecording(); } catch { }
        }
    }

    private static byte[] ConvertLoopbackToPcm16(byte[] src, int bytesRecorded, WaveFormat fmt, int targetChannels)
    {
        int srcChannels = Math.Max(1, fmt.Channels);
        if (fmt.Encoding == WaveFormatEncoding.IeeeFloat && fmt.BitsPerSample == 32)
        {
            int frames = bytesRecorded / (4 * srcChannels);
            var dst = new byte[frames * targetChannels * 2];
            int di = 0;
            for (int f = 0; f < frames; f++)
            {
                int baseOffset = f * srcChannels * 4;
                for (int c = 0; c < targetChannels; c++)
                {
                    int srcCh = Math.Min(c, srcChannels - 1);
                    float sample = BitConverter.ToSingle(src, baseOffset + srcCh * 4);
                    short s16 = (short)Math.Clamp(sample * 32767f, -32768f, 32767f);
                    dst[di++] = (byte)(s16 & 0xFF);
                    dst[di++] = (byte)((s16 >> 8) & 0xFF);
                }
            }
            return dst;
        }
        if (fmt.Encoding == WaveFormatEncoding.Pcm && fmt.BitsPerSample == 16 && srcChannels == targetChannels)
        {
            var copy = new byte[bytesRecorded];
            Buffer.BlockCopy(src, 0, copy, 0, bytesRecorded);
            return copy;
        }
        return Array.Empty<byte>();
    }

    private WasapiOut? CreateOutput(bool mic, int wasapiLatencyMs, Action<string> status)
    {
        if (!mic) return new WasapiOut(AudioClientShareMode.Shared, wasapiLatencyMs);

        var id = MicOutputDeviceId;
        if (string.IsNullOrEmpty(id))
        {
            status("Pick an output device for the microphone first");
            return null;
        }

        try
        {
            using var enumerator = new MMDeviceEnumerator();
            var device = enumerator.GetDevice(id);
            return new WasapiOut(device, AudioClientShareMode.Shared, true, wasapiLatencyMs);
        }
        catch (Exception)
        {
            status("The selected microphone output device is not available");
            return null;
        }
    }

    private static float PeakOf(byte[] pcm16, int byteCount)
    {
        int max = 0;
        for (int i = 0; i + 1 < byteCount; i += 2)
        {
            int sample = Math.Abs((int)BitConverter.ToInt16(pcm16, i));
            if (sample > max) max = sample;
        }
        return max / 32768f;
    }

    private static Task<bool> ReadExactAsync(NetworkStream stream, byte[] buffer, CancellationToken ct) =>
        ReadExactAsync(stream, buffer, 0, buffer.Length, ct);

    private static async Task<bool> ReadExactAsync(NetworkStream stream, byte[] buffer, int startOffset, int count, CancellationToken ct)
    {
        int offset = 0;
        while (offset < count)
        {
            int n = await stream.ReadAsync(buffer.AsMemory(startOffset + offset, count - offset), ct);
            if (n == 0) return false;
            offset += n;
        }
        return true;
    }
}
