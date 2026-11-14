using System.ComponentModel;
using System.Diagnostics;
using NAudio.CoreAudioApi;
using Windows.Devices.Enumeration;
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
    private readonly Dictionary<string, AudioPlaybackConnection> _connections = new();
    private long _lastClosedTick;

    /// <summary>Raised with (deviceId, isConnected) whenever a connection opens or closes.</summary>
    public event Action<string, bool>? ConnectionChanged;

    public async Task<IReadOnlyList<BluetoothDeviceItem>> GetPairedDevicesAsync()
    {
        var infos = await DeviceInformation.FindAllAsync(AudioPlaybackConnection.GetDeviceSelector());

        return infos
            .Select(i => new BluetoothDeviceItem
            {
                Id = i.Id,
                Name = string.IsNullOrWhiteSpace(i.Name) ? "Unknown device" : i.Name,
                Status = _connections.ContainsKey(i.Id) ? "Connected" : "Paired"
            })
            .ToList();
    }

    public async Task ConnectAsync(string deviceId)
    {
        if (_connections.ContainsKey(deviceId)) return;

        // Windows needs a moment to finish tearing down the previous link; reconnecting too fast
        // leaves the new audio session silent.
        long sinceClose = Environment.TickCount64 - _lastClosedTick;
        if (sinceClose < 1500) await Task.Delay((int)(1500 - sinceClose));

        var connection = AudioPlaybackConnection.TryCreateFromId(deviceId)
            ?? throw new InvalidOperationException("Windows could not create a connection for this device.");

        connection.StateChanged += (sender, _) =>
        {
            if (sender.State == AudioPlaybackConnectionState.Closed)
            {
                // Ignore a late event from an old connection: it must not drop a newer one.
                if (_connections.TryGetValue(deviceId, out var current) && ReferenceEquals(current, sender))
                {
                    _connections.Remove(deviceId);
                    _lastClosedTick = Environment.TickCount64;
                    ConnectionChanged?.Invoke(deviceId, false);
                }
                try { sender.Dispose(); } catch { /* already disposed */ }
            }
        };

        // StartAsync lets the phone see this PC as an audio output; OpenAsync opens the link from our side.
        await connection.StartAsync();
        var result = await connection.OpenAsync();

        if (result.Status != AudioPlaybackConnectionOpenResultStatus.Success)
        {
            connection.Dispose();
            throw new InvalidOperationException(result.Status switch
            {
                AudioPlaybackConnectionOpenResultStatus.RequestTimedOut =>
                    "The device did not respond. Make sure it is nearby and its Bluetooth is on.",
                AudioPlaybackConnectionOpenResultStatus.DeniedBySystem =>
                    "Windows denied the connection.",
                _ => $"Connection failed ({result.Status})."
            });
        }

        _connections[deviceId] = connection;
        ConnectionChanged?.Invoke(deviceId, true);

        _ = Task.Run(RefreshOwnAudioSessionAsync);
    }

    /// <summary>
    /// Sound check after connecting: if Audio Hub's own audio session stays silent for a few seconds,
    /// mute and unmute it once (the same nudge you would do in the volume mixer). Only one attempt per
    /// connection, and never if the user muted Audio Hub on purpose.
    /// </summary>
    private static async Task RefreshOwnAudioSessionAsync()
    {
        try
        {
            await Task.Delay(3000);
            using var enumerator = new MMDeviceEnumerator();
            using var device = enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
            int pid = Environment.ProcessId;

            // Listen for 2 seconds. Any sound from our session means everything is fine.
            for (int tick = 0; tick < 20; tick++)
            {
                var sessions = device.AudioSessionManager.Sessions;
                for (int i = 0; i < sessions.Count; i++)
                {
                    var s = sessions[i];
                    if (s.GetProcessID == pid && s.AudioMeterInformation.MasterPeakValue > 0.001f) return;
                }
                await Task.Delay(100);
            }

            var all = device.AudioSessionManager.Sessions;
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

    public void Disconnect(string deviceId)
    {
        if (_connections.Remove(deviceId, out var connection))
        {
            _lastClosedTick = Environment.TickCount64;
            connection.Dispose();
            ConnectionChanged?.Invoke(deviceId, false);
        }
    }

    public void Dispose()
    {
        foreach (var connection in _connections.Values) connection.Dispose();
        _connections.Clear();
    }
}
