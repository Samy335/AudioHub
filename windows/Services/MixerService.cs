using System.Diagnostics;
using NAudio.CoreAudioApi;
using NAudio.CoreAudioApi.Interfaces; // AudioSessionState lives here in some NAudio versions

namespace AudioHub.Services;

public sealed record MixerApp(string Id, string Name, float Volume, bool Mute, float Peak, bool Active);

public sealed record MixerSnapshot(
    string Device, float MasterVolume, bool MasterMute, float MasterPeak, IReadOnlyList<MixerApp> Apps);

/// <summary>
/// Reads and changes the Windows volume mixer: the master volume of the default speakers and the
/// volume of every app that is playing sound (like the built-in Volume Mixer or EarTrumpet).
/// Sessions of the same program (for example all Chrome processes) are grouped into one entry.
/// </summary>
public sealed class MixerService : IDisposable
{
    public const string MasterId = "master";

    private readonly MMDeviceEnumerator _enumerator = new();
    private readonly Dictionary<int, (string Id, string Name)> _processCache = new();
    private readonly object _lock = new();
    private MMDevice? _device;
    private long _lastDeviceCheckTick;
    private long _lastSessionRefreshTick;

    private sealed class Group
    {
        public string Name = "";
        public float Volume;
        public bool Mute = true;
        public float Peak;
        public bool Active;
    }

    public MixerSnapshot Snapshot(bool includePeaks = true)
    {
        lock (_lock)
        {
            var device = GetDevice();
            var groups = new Dictionary<string, Group>();

            foreach (var session in EnumerateSessions(device, forceRefresh: false))
            {
                if (session.State == AudioSessionState.AudioSessionStateExpired) continue;

                var (id, name) = Identify(session);
                var volume = session.SimpleAudioVolume;

                if (!groups.TryGetValue(id, out var group))
                {
                    group = new Group { Name = name };
                    groups[id] = group;
                }

                group.Volume = Math.Max(group.Volume, volume.Volume);
                group.Mute &= volume.Mute;
                if (includePeaks) group.Peak = Math.Max(group.Peak, session.AudioMeterInformation.MasterPeakValue);
                group.Active |= session.State == AudioSessionState.AudioSessionStateActive;
            }

            var apps = groups
                .Select(g => new MixerApp(g.Key, g.Value.Name, g.Value.Volume, g.Value.Mute, g.Value.Peak, g.Value.Active))
                .OrderBy(a => a.Name, StringComparer.OrdinalIgnoreCase)
                .ToList();

            return new MixerSnapshot(
                device.FriendlyName,
                device.AudioEndpointVolume.MasterVolumeLevelScalar,
                device.AudioEndpointVolume.Mute,
                includePeaks ? device.AudioMeterInformation.MasterPeakValue : 0f,
                apps);
        }
    }

    public void SetVolume(string id, float value)
    {
        value = Math.Clamp(value, 0f, 1f);
        lock (_lock)
        {
            var device = GetDevice();
            if (id == MasterId)
            {
                device.AudioEndpointVolume.MasterVolumeLevelScalar = value;
                return;
            }

            foreach (var session in EnumerateSessions(device))
            {
                if (Identify(session).Id == id) session.SimpleAudioVolume.Volume = value;
            }
        }
    }

    public void SetMute(string id, bool mute)
    {
        lock (_lock)
        {
            var device = GetDevice();
            if (id == MasterId)
            {
                device.AudioEndpointVolume.Mute = mute;
                return;
            }

            foreach (var session in EnumerateSessions(device))
            {
                if (Identify(session).Id == id) session.SimpleAudioVolume.Mute = mute;
            }
        }
    }

    // The default speakers can change (headphones plugged in, Bluetooth connected), so check every 2s.
    private MMDevice GetDevice()
    {
        long now = Environment.TickCount64;
        if (_device != null && now - _lastDeviceCheckTick < 2000) return _device;
        _lastDeviceCheckTick = now;

        var current = _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
        if (_device != null && _device.ID == current.ID)
        {
            current.Dispose();
            return _device;
        }
        _device?.Dispose();
        _device = current;
        _lastSessionRefreshTick = 0; // force session refresh on new device
        return current;
    }

    private IEnumerable<AudioSessionControl> EnumerateSessions(MMDevice device, bool forceRefresh = false)
    {
        var manager = device.AudioSessionManager;
        long now = Environment.TickCount64;
        if (forceRefresh || now - _lastSessionRefreshTick >= 2000)
        {
            manager.RefreshSessions();
            _lastSessionRefreshTick = now;
        }
        var sessions = manager.Sessions;
        for (int i = 0; i < sessions.Count; i++) yield return sessions[i];
    }

    public void Dispose()
    {
        lock (_lock)
        {
            _device?.Dispose();
            _device = null;
            _enumerator.Dispose();
        }
    }

    private (string Id, string Name) Identify(AudioSessionControl session)
    {
        if (session.IsSystemSoundsSession) return ("system-sounds", "System sounds");

        int pid = (int)session.GetProcessID;
        if (_processCache.TryGetValue(pid, out var cached)) return cached;

        string id = "pid-" + pid;
        string name = string.IsNullOrWhiteSpace(session.DisplayName) ? id : session.DisplayName;

        try
        {
            using var process = Process.GetProcessById(pid);
            id = process.ProcessName.ToLowerInvariant();
            name = process.ProcessName;
            try
            {
                var description = process.MainModule?.FileVersionInfo.FileDescription;
                if (!string.IsNullOrWhiteSpace(description)) name = description!;
            }
            catch
            {
                // Protected or elevated process: keep the plain process name.
            }
        }
        catch
        {
            // The process has already ended.
        }

        if (_processCache.Count > 300) _processCache.Clear();
        _processCache[pid] = (id, name);
        return (id, name);
    }
}
