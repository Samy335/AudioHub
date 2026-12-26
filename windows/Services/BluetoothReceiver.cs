using System.ComponentModel;
using System.Runtime.InteropServices;
using NAudio.CoreAudioApi;
using NAudio.CoreAudioApi.Interfaces;
using Windows.Devices.Bluetooth;
using Windows.Devices.Enumeration;
using Windows.Devices.Radios;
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
    private readonly Dictionary<string, Entry> _entries = new();
    private readonly HashSet<string> _busyIds = new();
    private readonly HashSet<string> _wantedConnected = new();
    private int _activeDisconnects;
    private long _lastDisconnectEndedTick;
    private int _nudgeGeneration;
    private Task _pendingClose = Task.CompletedTask;
    private long _lastClosedTick;

    /// <summary>Raised with (deviceId, isConnected) whenever a connection opens or closes.</summary>
    public event Action<string, bool>? ConnectionChanged;

    /// <summary>Checks whether the PC has an active Bluetooth adapter and turned-on radio.</summary>
    public async Task<string?> GetAdapterWarningAsync()
    {
        try
        {
            var adapter = await BluetoothAdapter.GetDefaultAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(4));
            if (adapter == null)
                return "No Bluetooth adapter found on this PC. Use Wi-Fi mode or plug in a Bluetooth dongle.";

            var radio = await adapter.GetRadioAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(4));
            if (radio != null && radio.State != RadioState.On)
                return "PC Bluetooth is turned OFF. Turn it on in Windows Bluetooth Settings.";
        }
        catch
        {
            // Ignore adapter query failure on locked-down systems; DeviceInformation query still runs.
        }
        return null;
    }

    public async Task<IReadOnlyList<BluetoothDeviceItem>> GetPairedDevicesAsync()
    {
        var infos = await DeviceInformation.FindAllAsync(AudioPlaybackConnection.GetDeviceSelector())
            .AsTask()
            .WaitAsync(TimeSpan.FromSeconds(8));

        lock (_lock)
        {
            var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            var list = new List<BluetoothDeviceItem>();
            foreach (var info in infos)
            {
                if (string.IsNullOrWhiteSpace(info.Id) || !seen.Add(info.Id)) continue;
                bool isConnected = _entries.TryGetValue(info.Id, out var e)
                    && e.Connection.State == AudioPlaybackConnectionState.Opened;
                list.Add(new BluetoothDeviceItem
                {
                    Id = info.Id,
                    Name = string.IsNullOrWhiteSpace(info.Name) ? "Unknown device" : info.Name,
                    Status = isConnected ? "Connected" : "Paired"
                });
            }
            return list;
        }
    }

    public async Task ConnectAsync(string deviceId)
    {
        if (string.IsNullOrWhiteSpace(deviceId))
            throw new InvalidOperationException("No Bluetooth device selected.");

        Entry? existingEntry;
        lock (_lock)
        {
            if (_entries.TryGetValue(deviceId, out existingEntry) &&
                existingEntry.Connection.State == AudioPlaybackConnectionState.Opened)
                return;

            if (!_busyIds.Add(deviceId)) return;
        }

        try
        {
            var radioWarning = await GetAdapterWarningAsync();
            if (radioWarning != null) throw new InvalidOperationException(radioWarning);

            // Wait for any in-flight manual disconnect/Dispose to fully finish first.
            Task closing;
            lock (_lock) closing = _pendingClose;
            try { await closing; } catch { }

            long sinceClose = Environment.TickCount64 - Volatile.Read(ref _lastClosedTick);
            if (sinceClose is >= 0 and < 1500)
                await Task.Delay((int)(1500 - sinceClose));

            // 1. If we already started an AudioPlaybackConnection for this device, reuse it!
            // Disposing & recreating it after a tablet disconnect is what causes Windows A2DP Sink
            // to drop immediately on the next OpenAsync() in the same process.
            if (existingEntry != null)
            {
                try
                {
                    var reuseResult = await existingEntry.Connection.OpenAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(15));
                    if (reuseResult.Status != AudioPlaybackConnectionOpenResultStatus.Success)
                        throw BuildOpenFailure(reuseResult);

                    await WaitForOpenedAsync(existingEntry.Connection);
                    if (existingEntry.Connection.State == AudioPlaybackConnectionState.Opened)
                    {
                        lock (_lock) _wantedConnected.Add(deviceId);
                        ConnectionChanged?.Invoke(deviceId, true);
                        ScheduleAudioSessionRefresh();
                        return;
                    }

                    // Reused instance still stayed closed; dispose and recreate fresh below.
                    throw new COMException("Reused connection closed immediately.");
                }
                catch (InvalidOperationException)
                {
                    throw;
                }
                catch
                {
                    // Stale connection (e.g. Bluetooth radio toggled or device re-paired): tear down and recreate below.
                    lock (_lock) _entries.Remove(deviceId);
                    var staleDispose = DisposeConnectionAsync(existingEntry.Connection, existingEntry.Handler);
                    lock (_lock) _pendingClose = staleDispose;
                    try { await staleDispose; } catch { }
                    await Task.Delay(800);
                }
            }

            // 2. First time connecting to this device in this session: create, StartAsync, and OpenAsync.
            AudioPlaybackConnection? connection = null;
            TypedEventHandler<AudioPlaybackConnection, object>? handler = null;
            bool registered = false;

            try
            {
                connection = AudioPlaybackConnection.TryCreateFromId(deviceId)
                    ?? throw new InvalidOperationException("Windows could not initialize Bluetooth audio for this device. Try refreshing the list or re-pairing.");

                handler = (sender, _) =>
                {
                    bool open = sender.State == AudioPlaybackConnectionState.Opened;
                    if (!open)
                    {
                        bool deferOrSuppress;
                        lock (_lock)
                        {
                            // Disposing one AudioPlaybackConnection can make Windows transiently bounce
                            // sibling A2DP connections (even slightly after Dispose returns).
                            long sinceDisconnect = Environment.TickCount64 - Volatile.Read(ref _lastDisconnectEndedTick);
                            deferOrSuppress = (_activeDisconnects > 0 || sinceDisconnect is >= 0 and < 5000)
                                && _wantedConnected.Contains(deviceId);
                            if (!deferOrSuppress) _wantedConnected.Remove(deviceId);
                        }
                        if (deferOrSuppress)
                        {
                            _ = VerifySiblingStateAsync(deviceId, sender);
                            return;
                        }
                    }
                    else
                    {
                        lock (_lock) _wantedConnected.Add(deviceId);
                        ScheduleAudioSessionRefresh();
                    }
                    ConnectionChanged?.Invoke(deviceId, open);
                };
                connection.StateChanged += handler;

                await connection.StartAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(12));

                lock (_lock)
                {
                    _entries[deviceId] = new Entry { Connection = connection, Handler = handler };
                    registered = true;
                }

                await Task.Delay(250);
                var result = await connection.OpenAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(15));
                if (result.Status != AudioPlaybackConnectionOpenResultStatus.Success)
                    throw BuildOpenFailure(result);

                await WaitForOpenedAsync(connection);
                if (connection.State == AudioPlaybackConnectionState.Closed)
                {
                    throw new InvalidOperationException(
                        "The phone closed the Bluetooth audio connection immediately. " +
                        "On your phone's Bluetooth settings for this PC, make sure 'Media audio' is enabled and no other Bluetooth headset is active.");
                }

                lock (_lock) _wantedConnected.Add(deviceId);
                ConnectionChanged?.Invoke(deviceId, true);
                ScheduleAudioSessionRefresh();
            }
            finally
            {
                // Only dispose if StartAsync() itself failed before registration.
                // Once started, keep the AudioPlaybackConnection alive so reconnects work cleanly.
                if (!registered && connection != null)
                {
                    var cleanup = DisposeConnectionAsync(connection, handler);
                    lock (_lock) _pendingClose = cleanup;
                    try { await cleanup; } catch { }
                }
            }
        }
        catch (TimeoutException)
        {
            throw new InvalidOperationException("Bluetooth timed out waiting for Windows/the phone. Toggle Bluetooth off/on and try again.");
        }
        finally
        {
            lock (_lock) _busyIds.Remove(deviceId);
        }
    }

    private static async Task WaitForOpenedAsync(AudioPlaybackConnection connection)
    {
        for (int i = 0; i < 6 && connection.State == AudioPlaybackConnectionState.Closed; i++)
            await Task.Delay(50);
    }

    private static InvalidOperationException BuildOpenFailure(AudioPlaybackConnectionOpenResult result)
    {
        string detail = result.ExtendedError != null && !string.IsNullOrWhiteSpace(result.ExtendedError.Message)
            ? $" ({result.ExtendedError.Message.Trim()})"
            : "";
        return new InvalidOperationException(result.Status switch
        {
            AudioPlaybackConnectionOpenResultStatus.RequestTimedOut =>
                "The phone did not respond. Make sure its Bluetooth is on and it is within range.",
            AudioPlaybackConnectionOpenResultStatus.DeniedBySystem =>
                $"Windows denied the Bluetooth audio connection{detail}. Check Windows Bluetooth settings.",
            _ => $"Bluetooth connection failed: {result.Status}{detail}."
        });
    }

    /// <summary>
    /// Disconnects asynchronously on a background thread so WinRT's 2-4 second A2DP teardown
    /// never freezes the UI, and records the close timestamp AFTER Dispose() actually finishes.
    /// </summary>
    public async Task DisconnectAsync(string deviceId)
    {
        Entry? entry;
        List<(string Id, Entry Entry)> siblingTargets;
        lock (_lock)
        {
            _wantedConnected.Remove(deviceId);
            if (!_entries.Remove(deviceId, out entry)) return;
            _activeDisconnects++;
            siblingTargets = _entries
                .Where(kv => kv.Key != deviceId && _wantedConnected.Contains(kv.Key))
                .Select(kv => (kv.Key, kv.Value))
                .ToList();
        }

        try
        {
            var disposeTask = DisposeConnectionAsync(entry.Connection, entry.Handler);
            lock (_lock) _pendingClose = disposeTask;

            await disposeTask;
            ConnectionChanged?.Invoke(deviceId, false);

            if (siblingTargets.Count > 0)
            {
                await Task.Delay(400);
                foreach (var (sibId, sibEntry) in siblingTargets)
                {
                    if (sibEntry.Connection.State == AudioPlaybackConnectionState.Opened)
                    {
                        ConnectionChanged?.Invoke(sibId, true);
                        continue;
                    }

                    bool restored = await TryReattachSiblingAsync(sibId, sibEntry);
                    if (restored)
                    {
                        ConnectionChanged?.Invoke(sibId, true);
                        ScheduleAudioSessionRefresh();
                    }
                    else
                    {
                        lock (_lock) _wantedConnected.Remove(sibId);
                        ConnectionChanged?.Invoke(sibId, false);
                    }
                }
            }
        }
        finally
        {
            Volatile.Write(ref _lastDisconnectEndedTick, Environment.TickCount64);
            lock (_lock) _activeDisconnects--;
        }
    }

    private async Task VerifySiblingStateAsync(string deviceId, AudioPlaybackConnection connection)
    {
        await Task.Delay(500);
        bool stillWanted;
        lock (_lock) stillWanted = _wantedConnected.Contains(deviceId);
        if (!stillWanted) return;

        if (connection.State == AudioPlaybackConnectionState.Opened)
        {
            ConnectionChanged?.Invoke(deviceId, true);
            return;
        }

        // Wait if DisconnectAsync is still running its own restore loop.
        bool disconnecting;
        lock (_lock) disconnecting = _activeDisconnects > 0;
        if (disconnecting) return;

        Entry? entry;
        lock (_lock) _entries.TryGetValue(deviceId, out entry);
        bool reopened = entry != null && ReferenceEquals(entry.Connection, connection)
            ? await TryReattachSiblingAsync(deviceId, entry)
            : false;

        if (reopened)
        {
            ConnectionChanged?.Invoke(deviceId, true);
            ScheduleAudioSessionRefresh();
        }
        else
        {
            lock (_lock) _wantedConnected.Remove(deviceId);
            ConnectionChanged?.Invoke(deviceId, false);
        }
    }

    private async Task<bool> TryReattachSiblingAsync(string sibId, Entry sibEntry)
    {
        // 1. Try re-opening the existing AudioPlaybackConnection first.
        try
        {
            var res = await sibEntry.Connection.OpenAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(8));
            if (res.Status == AudioPlaybackConnectionOpenResultStatus.Success)
            {
                await WaitForOpenedAsync(sibEntry.Connection);
                if (sibEntry.Connection.State == AudioPlaybackConnectionState.Opened)
                    return true;
            }
        }
        catch { }

        // 2. Disposing another device's AudioPlaybackConnection can invalidate this instance;
        //    recreate a fresh AudioPlaybackConnection so it re-attaches cleanly.
        lock (_lock)
        {
            if (_entries.TryGetValue(sibId, out var cur) && ReferenceEquals(cur, sibEntry))
                _entries.Remove(sibId);
        }
        try { await DisposeConnectionAsync(sibEntry.Connection, sibEntry.Handler); } catch { }
        await Task.Delay(350);

        AudioPlaybackConnection? fresh = null;
        TypedEventHandler<AudioPlaybackConnection, object>? handler = null;
        bool registered = false;
        try
        {
            fresh = AudioPlaybackConnection.TryCreateFromId(sibId);
            if (fresh == null) return false;

            handler = (sender, _) =>
            {
                bool open = sender.State == AudioPlaybackConnectionState.Opened;
                if (!open)
                {
                    bool deferOrSuppress;
                    lock (_lock)
                    {
                        long sinceDisconnect = Environment.TickCount64 - Volatile.Read(ref _lastDisconnectEndedTick);
                        deferOrSuppress = (_activeDisconnects > 0 || sinceDisconnect is >= 0 and < 5000)
                            && _wantedConnected.Contains(sibId);
                        if (!deferOrSuppress) _wantedConnected.Remove(sibId);
                    }
                    if (deferOrSuppress)
                    {
                        _ = VerifySiblingStateAsync(sibId, sender);
                        return;
                    }
                }
                else
                {
                    lock (_lock) _wantedConnected.Add(sibId);
                }
                ConnectionChanged?.Invoke(sibId, open);
            };
            fresh.StateChanged += handler;

            await fresh.StartAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(10));
            lock (_lock)
            {
                _entries[sibId] = new Entry { Connection = fresh, Handler = handler };
                registered = true;
            }

            await Task.Delay(200);
            var res = await fresh.OpenAsync().AsTask().WaitAsync(TimeSpan.FromSeconds(10));
            if (res.Status != AudioPlaybackConnectionOpenResultStatus.Success)
                return false;

            await WaitForOpenedAsync(fresh);
            return fresh.State == AudioPlaybackConnectionState.Opened;
        }
        catch
        {
            return false;
        }
        finally
        {
            if (!registered && fresh != null)
            {
                try { await DisposeConnectionAsync(fresh, handler); } catch { }
            }
        }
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

    private void ScheduleAudioSessionRefresh()
    {
        int gen = Interlocked.Increment(ref _nudgeGeneration);
        _ = Task.Run(() => RefreshOwnAudioSessionAsync(gen));
    }

    /// <summary>
    /// Wakes Windows' A2DP sink audio session after connect/reconnect. On Windows 10/11,
    /// AudioPlaybackConnection sometimes leaves Audio Hub's session gain latched at 0 until
    /// a mute/unmute state change event forces audiodg to re-apply playback gain.
    /// Runs on every Opened transition (single-flight), checks both early and late in case
    /// Windows creates the session slowly, and never overrides an intentional user mute.
    /// </summary>
    private async Task RefreshOwnAudioSessionAsync(int generation)
    {
        try
        {
            // Check twice: quickly (~700ms) for instant reconnects, then again (~2200ms later)
            // in case Windows takes a couple of seconds to spin up the AudioSessionControl.
            int[] delaysMs = [700, 1500, 1800];
            bool nudgedAny = false;
            int pid = Environment.ProcessId;

            foreach (int delay in delaysMs)
            {
                await Task.Delay(delay);
                if (Volatile.Read(ref _nudgeGeneration) != generation) return;

                using var enumerator = new MMDeviceEnumerator();
                using var device = enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
                var manager = device.AudioSessionManager;
                manager.RefreshSessions();
                var sessions = manager.Sessions;

                bool foundSession = false;
                bool hasAudioPeak = false;

                for (int i = 0; i < sessions.Count; i++)
                {
                    using var session = sessions[i];
                    if (session.GetProcessID != pid) continue;
                    if (session.State == AudioSessionState.AudioSessionStateExpired) continue;

                    foundSession = true;
                    if (session.AudioMeterInformation.MasterPeakValue > 0.001f)
                    {
                        hasAudioPeak = true;
                        break;
                    }
                }

                // Audio is already flowing normally — don't touch mute.
                if (hasAudioPeak) return;

                if (foundSession)
                {
                    manager.RefreshSessions();
                    var freshSessions = manager.Sessions;
                    for (int i = 0; i < freshSessions.Count; i++)
                    {
                        using var session = freshSessions[i];
                        if (session.GetProcessID != pid) continue;
                        if (session.State == AudioSessionState.AudioSessionStateExpired) continue;

                        var volume = session.SimpleAudioVolume;
                        if (volume.Mute) continue; // muted on purpose by the user

                        // Force audiodg to re-apply gain; try/finally guarantees we never leave it muted.
                        float savedVol = volume.Volume;
                        try
                        {
                            volume.Mute = true;
                            await Task.Delay(120);
                        }
                        finally
                        {
                            try { volume.Mute = false; } catch { }
                            try { if (Math.Abs(volume.Volume - savedVol) > 0.001f) volume.Volume = savedVol; } catch { }
                        }
                        nudgedAny = true;
                    }

                    // If we already nudged once on the first pass and the session still existed,
                    // wait briefly on the next iteration only to catch a late-created session or re-nudge once.
                    if (nudgedAny && delay >= 1500) return;
                }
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
            entries = _entries.Values.ToList();
            _entries.Clear();
        }
        foreach (var entry in entries)
        {
            try { entry.Connection.StateChanged -= entry.Handler; } catch { }
            try { entry.Connection.Dispose(); } catch { }
        }
    }
}
