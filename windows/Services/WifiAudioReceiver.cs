using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using NAudio.CoreAudioApi;
using NAudio.Wave;
using NAudio.Wave.SampleProviders;

namespace AudioHub.Services;

public sealed record OutputDeviceInfo(string Id, string Name);

/// <summary>
/// Receives raw PCM audio over TCP and plays it. Several phones/streams can connect at once.
/// Every connection first goes through the pairing handshake (see <see cref="DeviceAuth"/>); only paired
/// phones are accepted.
///
/// After the handshake (all little-endian):
///   bytes 0-3   magic: "BAH1" = phone audio (played on the default speakers)
///                      "BAM1" = phone microphone (played on the output device chosen for the mic)
///   bytes 4-7   sample rate (int32)      e.g. 48000
///   bytes 8-9   channels (int16)         1 or 2
///   bytes 10-11 bits per sample (int16)  16
///   then        raw interleaved PCM until the sender disconnects
/// </summary>
public sealed class WifiAudioReceiver : IDisposable
{
    public const int Port = 5530;

    private const uint MagicAudio = 0x31484142; // bytes 'B','A','H','1'
    private const uint MagicMic = 0x314D4142;   // bytes 'B','A','M','1'

    private const string WaitingAudio = "Waiting for a device…";
    private const string WaitingMic = "Waiting for phone microphone…";

    private readonly DeviceAuth _auth;
    private readonly Dictionary<string, List<string>> _peers = new();

    private TcpListener? _listener;
    private DiscoveryResponder? _discovery;
    private ControlServer? _control;
    private CancellationTokenSource? _cts;
    private volatile VolumeSampleProvider? _volumeProvider;
    private float _volume = 0.8f;

    public WifiAudioReceiver(DeviceAuth auth) => _auth = auth;

    public event Action<string>? StatusChanged;
    public event Action<float>? LevelChanged;
    public event Action<string>? MicStatusChanged;
    public event Action<float>? MicLevelChanged;
    public event Action<bool>? ListeningChanged;

    /// <summary>
    /// Which phones are connected over Wi-Fi. Kind is "audio", "mic" or "mixer"; the text lists the phones,
    /// or is null when none is connected.
    /// </summary>
    public event Action<string, string?>? ConnectionChanged;

    /// <summary>Output device (usually a virtual audio cable) that receives the phone microphone.</summary>
    public string? MicOutputDeviceId { get; set; }

    public bool IsListening => _listener != null;

    public float Volume
    {
        get => _volume;
        set
        {
            _volume = Math.Clamp(value, 0f, 1f);
            var provider = _volumeProvider;
            if (provider != null) provider.Volume = _volume;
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

        // Optional: lets the phone app control this PC's volume mixer, and pair.
        try
        {
            _control = new ControlServer(_auth);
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
        foreach (var kind in new[] { "audio", "mic", "mixer" }) ConnectionChanged?.Invoke(kind, null);

        ListeningChanged?.Invoke(false);
    }

    public void Dispose() => Stop();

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

            // Every connection gets its own session so audio and microphone can run together.
            _ = Task.Run(() => HandleClientAsync(client, ct));
        }
    }

    private void Report(bool? mic, string text)
    {
        if (mic == true) MicStatusChanged?.Invoke(text);
        else StatusChanged?.Invoke(text);
    }

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        bool? isMic = null;
        string? trackKind = null;
        string trackLabel = "";
        try
        {
            using (client)
            {
                client.NoDelay = true;
                var remote = (client.Client.RemoteEndPoint as IPEndPoint)?.Address.ToString() ?? "unknown";
                var stream = client.GetStream();

                // ---- Only paired phones get any further ----
                var auth = await _auth.AuthenticateAsync(stream, remote, ct);
                if (!auth.Accepted || auth.JustPaired) return;

                // ---- Header ----
                var header = new byte[12];
                if (!await ReadExactAsync(stream, header, ct)) return;

                uint magic = BitConverter.ToUInt32(header, 0);
                if (magic != MagicAudio && magic != MagicMic)
                {
                    StatusChanged?.Invoke($"Ignored an unknown sender at {remote}");
                    return;
                }

                bool mic = magic == MagicMic;
                isMic = mic;

                int rate = BitConverter.ToInt32(header, 4);
                int channels = BitConverter.ToInt16(header, 8);
                int bits = BitConverter.ToInt16(header, 10);

                if (bits != 16 || channels is < 1 or > 2 || rate is < 8000 or > 192000)
                {
                    Report(mic, $"Unsupported format from {remote} ({rate} Hz, {channels} ch, {bits}-bit)");
                    return;
                }

                // The microphone favours low delay; music favours smoothness.
                int prebufferMs = mic ? 60 : 100;
                int maxLatencyMs = mic ? 200 : 300;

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

                using var output = CreateOutput(mic, text => Report(mic, text));
                if (output == null) return;

                output.Init(volumeProvider.ToWaveProvider());
                if (!mic) _volumeProvider = volumeProvider;

                trackKind = mic ? "mic" : "audio";
                trackLabel = $"{auth.DeviceName} · {remote}";
                Track(trackKind, trackLabel, true);

                Report(mic, $"{(mic ? "Microphone" : "Receiving")} from {remote} · {rate / 1000.0:0.#} kHz {(channels == 2 ? "stereo" : "mono")}");

                // ---- Audio ----
                int blockAlign = format.BlockAlign;
                var data = new byte[16384 + blockAlign];
                int carry = 0; // bytes of an incomplete frame left over from the previous read
                bool playing = false;
                var meterClock = Stopwatch.StartNew();
                float peak = 0;

                try
                {
                    while (!ct.IsCancellationRequested)
                    {
                        int read = await stream.ReadAsync(data.AsMemory(carry, 16384), ct);
                        if (read == 0) break; // sender closed the connection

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
                            buffer.ClearBuffer(); // clock drift between devices: resync instead of lagging further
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
                    if (!mic) _volumeProvider = null;
                    try { output.Stop(); } catch { /* device may already be gone */ }
                }
            }
        }
        catch (OperationCanceledException) { }
        catch (Exception ex) when (ex is IOException or SocketException or ObjectDisposedException)
        {
            // Sender went away mid-stream; nothing to report.
        }
        catch (Exception ex)
        {
            Report(isMic, "Error: " + ex.Message);
        }
        finally
        {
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

    private WasapiOut? CreateOutput(bool mic, Action<string> status)
    {
        if (!mic) return new WasapiOut(AudioClientShareMode.Shared, 60);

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
            return new WasapiOut(device, AudioClientShareMode.Shared, true, 40);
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
}
