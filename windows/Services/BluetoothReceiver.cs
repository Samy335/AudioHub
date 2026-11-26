using System.ComponentModel;
using NAudio.CoreAudioApi;
using Windows.Devices.Enumeration;
using Windows.Foundation;
using Windows.Media.Audio;

namespace AudioHub.Services;

public sealed class BluetoothDeviceItem : INotifyPropertyChanged
{
    private string _status = "Paired";

    public required string Id { get; init; }
    public required string Name { get; init; }

    public string Status
    {
        get => _status;
        set
        {
            if (_status == value) return;
            _status = value;
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(Status)));
        }
    }

    public event PropertyChangedEventHandler? PropertyChanged;
}

/// <summary>
/// Makes this PC act as a Bluetooth speaker (A2DP sink) using the Windows
/// AudioPlaybackConnection API. Windows itself plays the audio; we only manage the connection.
/// Requires Windows 10 version 2004 or newer.
/// </summary>
public sealed class BluetoothReceiver : IDisposable
{
    private sealed class Entry
    {
        public required AudioPlaybackConnection Connection { get; init; }
        public required TypedEventHandler<AudioPlaybackConnection, object> Handler { get; init; }
    }

    private readonly object _lock = new();
    private readonly Dictionary<string, Entry> _connections = new();
    private Task _pendingClose = Task.CompletedTask;
    private long _lastClosedTick;

    /// <summary>Raised with (deviceId, isConnected) whenever a connection opens or closes.</summary>
    public event Action<string, bool>? ConnectionChanged;

    public async Task<IReadOnlyList<BluetoothDeviceItem>> GetPairedDevicesAsync()
    {
        var infos = await DeviceInformation.FindAllAsync(AudioPlaybackConnection.GetDeviceSelector());

        lock (_lock)
        {
            return infos
                .Select(i => new BluetoothDeviceItem
                {
                    Id = i.Id,
                    Name = string.IsNullOrWhiteSpace(i.Name) ? "Unknown device" : i.Name,
                    Status = _connections.ContainsKey(i.Id) ? "Connected" : "Paired"
                })
                .ToList();
        }
    }

    public async Task ConnectAsync(string deviceId)
    {
        lock (_lock)
        {
            if (_connections.ContainsKey(deviceId)) return;
        }

        // Wait for any in-flight disconnect/Dispose to fully finish first.
        Task closing;
        lock (_lock) closing = _pendingClose;
        try { await closing; } catch { }

        // Windows needs a brief settle window AFTER the previous AudioPlaybackConnection is fully
        // disposed; reconnecting too fast leaves the A2DP sink pipeline connected but silent.
        long sinceClose = Environment.TickCount64 - Volatile.Read(ref _lastClosedTick);
        if (sinceClose < 1500) await Task.Delay((int)(1500 - sinceClose));

        var connection = AudioPlaybackConnection.TryCreateFromId(deviceId)
            ?? throw new InvalidOperationException("Windows could not create a connection for this device.");

        TypedEventHandler<AudioPlaybackConnection, object> handler = (sender, _) =>
        {
            if (sender.State != AudioPlaybackConnectionState.Closed) return;

            bool removed = false;
            lock (_lock)
            {
                if (_connections.TryGetValue(deviceId, out var current) && ReferenceEquals(current.Connection, sender))
                {
                    _connections.Remove(deviceId);
                    removed = true;
                }
            }

            if (removed)
            {
                ConnectionChanged?.Invoke(deviceId, false);
                _ = DisposeConnectionAsync(sender, null);
            }
        };
        connection.StateChanged += handler;

        // StartAsync publishes this PC as an A2DP sink; give Bluetooth a brief moment before OpenAsync
        // so the phone negotiates the audio stream cleanly after a previous disconnect.
        await connection.StartAsync();
        await Task.Delay(250);
        var result = await connection.OpenAsync();

        if (result.Status != AudioPlaybackConnectionOpenResultStatus.Success)
        {
            await DisposeConnectionAsync(connection, handler);
            throw new InvalidOperationException(result.Status switch
            {
                AudioPlaybackConnectionOpenResultStatus.RequestTimedOut =>
                    "The device did not respond. Make sure it is nearby and its Bluetooth is on.",
                AudioPlaybackConnectionOpenResultStatus.DeniedBySystem =>
                    "Windows denied the connection.",
                _ => $"Connection failed ({result.Status})."
            });
        }

        lock (_lock)
        {
            _connections[deviceId] = new Entry { Connection = connection, Handler = handler };
        }
        ConnectionChanged?.Invoke(deviceId, true);

        _ = Task.Run(RefreshOwnAudioSessionAsync);
    }

    /// <summary>
    /// Disconnects asynchronously on a background thread so WinRT's 2-4 second A2DP teardown
    /// never freezes the UI, and records the close timestamp AFTER Dispose() actually finishes.
    /// </summary>
    public async Task DisconnectAsync(string deviceId)
    {
        Entry? entry;
        lock (_lock)
        {
            if (!_connections.Remove(deviceId, out entry)) return;
        }

        var disposeTask = DisposeConnectionAsync(entry.Connection, entry.Handler);
        lock (_lock) _pendingClose = disposeTask;

        await disposeTask;
        ConnectionChanged?.Invoke(deviceId, false);
    }

    private Task DisposeConnectionAsync(AudioPlaybackConnection connection, TypedEventHandler<AudioPlaybackConnection, object>? handler)
    {
        return Task.Run(() =>
        {
            try
            {
                if (handler != null) connection.StateChanged -= handler;
            }
            catch { }

            try
            {
                connection.Dispose();
            }
            catch { }

            // Record AFTER Dispose() finishes so the reconnect settle timer actually runs post-teardown.
            Volatile.Write(ref _lastClosedTick, Environment.TickCount64);
        });
    }

    /// <summary>
    /// Sound check after connecting: refreshes Windows audio sessions and, if Audio Hub's own
    /// A2DP sink session stays silent, nudges it (mute/unmute once) so Windows re-binds playback.
    /// Never overrides if the user muted Audio Hub on purpose.
    /// </summary>
    private static async Task RefreshOwnAudioSessionAsync()
    {
        try
        {
            await Task.Delay(1200);
            using var enumerator = new MMDeviceEnumerator();
            using var device = enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
            int pid = Environment.ProcessId;

            var manager = device.AudioSessionManager;

            // Listen for 2 seconds. Any sound from our session means everything is working.
            for (int tick = 0; tick < 20; tick++)
            {
                if (tick == 0 || tick == 10) manager.RefreshSessions();
                var sessions = manager.Sessions;
                for (int i = 0; i < sessions.Count; i++)
                {
                    var s = sessions[i];
                    if (s.GetProcessID == pid && s.AudioMeterInformation.MasterPeakValue > 0.001f) return;
                }
                await Task.Delay(100);
            }

            manager.RefreshSessions();
            var all = manager.Sessions;
            for (int i = 0; i < all.Count; i++)
            {
                var session = all[i];
                if (session.GetProcessID != pid) continue;

                var volume = session.SimpleAudioVolume;
                if (volume.Mute) continue; // muted on purpose

                volume.Mute = true;
                await Task.Delay(200);
                volume.Mute = false;
            }
        }
        catch
        {
            // Best effort only.
        }
    }

    public void Dispose()
    {
        List<Entry> entries;
        lock (_lock)
        {
            entries = _connections.Values.ToList();
            _connections.Clear();
        }
        foreach (var entry in entries)
        {
            try { entry.Connection.StateChanged -= entry.Handler; } catch { }
            try { entry.Connection.Dispose(); } catch { }
        }
    }
}
