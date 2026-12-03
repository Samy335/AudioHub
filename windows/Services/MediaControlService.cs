using System.IO;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using Windows.Media.Control;
using Windows.Storage.Streams;

namespace AudioHub.Services;

public sealed record MediaSnapshot(
    string SessionId,
    string AppId,
    string App,
    string Emblem,
    string Title,
    string Artist,
    bool Playing,
    long PositionMs,
    long DurationMs,
    bool CanSeek,
    DateTime SampledUtc,
    string? ArtBase64,
    string ArtHash);

/// <summary>
/// Reads ALL active Windows media sessions (Spotify, YouTube in browser, VLC, etc.) via WinRT
/// GlobalSystemMediaTransportControlsSessionManager and targets Play/Pause/Next/Previous to each
/// specific app independently.
/// </summary>
public sealed class MediaControlService
{
    private readonly object _lock = new();
    private GlobalSystemMediaTransportControlsSessionManager? _manager;
    private Task? _initTask;

    private IReadOnlyList<MediaSnapshot> _latest = Array.Empty<MediaSnapshot>();
    private Dictionary<string, GlobalSystemMediaTransportControlsSession> _sessionMap = new();
    private Dictionary<string, long> _startTicksMap = new();
    private readonly Dictionary<string, (string Key, string? Base64, string Hash)> _artCache = new();
    private DateTime _lastPollUtc = DateTime.MinValue;
    private int _polling;

    public MediaControlService()
    {
        _initTask = InitAsync();
    }

    private async Task InitAsync()
    {
        try
        {
            _manager = await GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
        }
        catch
        {
            _manager = null;
        }
    }

    public IReadOnlyList<MediaSnapshot> GetSnapshots()
    {
        if ((DateTime.UtcNow - _lastPollUtc).TotalMilliseconds >= 800
            && Interlocked.CompareExchange(ref _polling, 1, 0) == 0)
        {
            _ = PollAsync();
        }
        IReadOnlyList<MediaSnapshot> snap;
        lock (_lock) snap = _latest;
        if (snap.Count == 0) return snap;

        // Extrapolate live playback position between SMTC polls so progress bars stay smooth.
        var now = DateTime.UtcNow;
        var live = new List<MediaSnapshot>(snap.Count);
        foreach (var m in snap)
        {
            if (m.Playing && m.DurationMs > 0)
            {
                long delta = (long)(now - m.SampledUtc).TotalMilliseconds;
                long pos = Math.Clamp(m.PositionMs + Math.Max(0, delta), 0, m.DurationMs);
                live.Add(m with { PositionMs = pos });
            }
            else
            {
                live.Add(m);
            }
        }
        return live;
    }

    private async Task PollAsync()
    {
        try
        {
            if (_initTask != null && !_initTask.IsCompleted) await _initTask;
            var mgr = _manager;
            if (mgr == null) return;

            var sessions = mgr.GetSessions();
            var list = new List<MediaSnapshot>();
            var map = new Dictionary<string, GlobalSystemMediaTransportControlsSession>();
            var startTicksMap = new Dictionary<string, long>();
            var seenCounts = new Dictionary<string, int>(StringComparer.OrdinalIgnoreCase);

            foreach (var session in sessions)
            {
                if (session == null) continue;

                var playback = session.GetPlaybackInfo();
                var status = playback?.PlaybackStatus;
                if (status == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Closed) continue;
                bool playing = status == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing;

                string appId = session.SourceAppUserModelId ?? "";
                string baseId = string.IsNullOrWhiteSpace(appId) ? "media" : appId;
                seenCounts.TryGetValue(baseId, out int count);
                seenCounts[baseId] = count + 1;
                string sessionId = count == 0 ? baseId : $"{baseId}#{count + 1}";

                string title = "";
                string artist = "";
                IRandomAccessStreamReference? thumbRef = null;
                try
                {
                    var props = await session.TryGetMediaPropertiesAsync().AsTask().WaitAsync(TimeSpan.FromMilliseconds(1500));
                    if (props != null)
                    {
                        title = (props.Title ?? "").Trim();
                        artist = (props.Artist ?? "").Trim();
                        thumbRef = props.Thumbnail;
                    }
                }
                catch
                {
                    // Some players occasionally reject or stall property reads while switching tracks.
                }

                // Skip idle/empty sessions with no title and not playing.
                if (!playing && string.IsNullOrEmpty(title) && string.IsNullOrEmpty(artist)) continue;

                var (appName, emblem) = DetectAppAndEmblem(appId, title, artist);

                // Only re-read thumbnail when track/app changes for this sessionId.
                string artKey = $"{appId}|{title}|{artist}";
                string? artBase64 = null;
                string artHash = "";
                if (_artCache.TryGetValue(sessionId, out var cached) && cached.Key == artKey)
                {
                    artBase64 = cached.Base64;
                    artHash = cached.Hash;
                }
                else
                {
                    try
                    {
                        (artBase64, artHash) = await ReadThumbnailAsync(thumbRef).WaitAsync(TimeSpan.FromMilliseconds(1500));
                    }
                    catch
                    {
                        artBase64 = null;
                        artHash = "";
                    }
                    _artCache[sessionId] = (artKey, artBase64, artHash);
                }

                // Read timeline position & duration from SMTC and extrapolate elapsed time while playing.
                long posMs = 0;
                long durMs = 0;
                long startTicks = 0;
                bool canSeek = false;
                var nowUtc = DateTime.UtcNow;
                try
                {
                    var tl = session.GetTimelineProperties();
                    if (tl != null)
                    {
                        startTicks = tl.StartTime.Ticks;
                        var dur = tl.EndTime - tl.StartTime;
                        if (dur > TimeSpan.Zero && dur < TimeSpan.FromHours(48))
                        {
                            durMs = (long)dur.TotalMilliseconds;
                            var pos = tl.Position - tl.StartTime;
                            if (playing && tl.LastUpdatedTime > DateTimeOffset.MinValue)
                            {
                                var elapsed = DateTimeOffset.UtcNow - tl.LastUpdatedTime;
                                if (elapsed > TimeSpan.Zero && elapsed < TimeSpan.FromHours(12))
                                    pos += elapsed;
                            }
                            posMs = Math.Clamp((long)pos.TotalMilliseconds, 0, durMs);
                            canSeek = playback?.Controls?.IsPlaybackPositionEnabled ?? true;
                        }
                    }
                }
                catch { }

                map[sessionId] = session;
                startTicksMap[sessionId] = startTicks;
                list.Add(new MediaSnapshot(sessionId, appId, appName, emblem, title, artist, playing, posMs, durMs, canSeek, nowUtc, artBase64, artHash));
            }

            // Prune stale art cache entries for closed sessions.
            if (_artCache.Count > 24)
            {
                var activeIds = new HashSet<string>(map.Keys);
                foreach (var k in _artCache.Keys.Where(k => !activeIds.Contains(k)).ToList()) _artCache.Remove(k);
            }

            lock (_lock)
            {
                _latest = list;
                _sessionMap = map;
                _startTicksMap = startTicksMap;
                _lastPollUtc = DateTime.UtcNow;
            }
        }
        catch
        {
            // Best effort only.
        }
        finally
        {
            Interlocked.Exchange(ref _polling, 0);
        }
    }

    public async Task ExecuteAsync(string action, string? sessionId = null, long? positionMs = null)
    {
        try
        {
            if (_initTask != null && !_initTask.IsCompleted) await _initTask;

            GlobalSystemMediaTransportControlsSession? target = null;
            long startTicks = 0;
            if (!string.IsNullOrEmpty(sessionId))
            {
                lock (_lock)
                {
                    _sessionMap.TryGetValue(sessionId, out target);
                    _startTicksMap.TryGetValue(sessionId, out startTicks);
                }
            }
            target ??= _manager?.GetCurrentSession();

            if (target != null)
            {
                if (action == "seek" && positionMs.HasValue)
                {
                    long reqTicks = startTicks + Math.Max(0L, positionMs.Value) * 10_000L;
                    bool sought = await target.TryChangePlaybackPositionAsync(reqTicks);
                    if (sought)
                    {
                        _lastPollUtc = DateTime.MinValue;
                        return;
                    }
                }

                bool ok = action switch
                {
                    "play_pause" => await target.TryTogglePlayPauseAsync(),
                    "play" => await target.TryPlayAsync(),
                    "pause" => await target.TryPauseAsync(),
                    "next" => await target.TrySkipNextAsync(),
                    "prev" => await target.TrySkipPreviousAsync(),
                    _ => false
                };
                if (ok)
                {
                    _lastPollUtc = DateTime.MinValue; // trigger quick refresh
                    return;
                }
            }
        }
        catch
        {
            // Fall through to virtual media keys only if no specific session was targeted.
        }

        if (string.IsNullOrEmpty(sessionId))
        {
            byte vk = action switch
            {
                "play_pause" or "play" or "pause" => VK_MEDIA_PLAY_PAUSE,
                "next" => VK_MEDIA_NEXT_TRACK,
                "prev" => VK_MEDIA_PREV_TRACK,
                _ => 0
            };
            if (vk != 0) SendMediaKey(vk);
        }
    }

    private static (string AppName, string Emblem) DetectAppAndEmblem(string appId, string title, string artist)
    {
        string id = appId.ToLowerInvariant();
        string combined = $"{id} {title.ToLowerInvariant()} {artist.ToLowerInvariant()}";

        if (id.Contains("spotify")) return ("Spotify", "spotify");
        if (combined.Contains("youtube music")) return ("YouTube Music", "youtube");
        if (combined.Contains("youtube")) return ("YouTube", "youtube");
        if (id.Contains("vlc")) return ("VLC", "vlc");
        if (id.Contains("discord")) return ("Discord", "discord");
        if (id.Contains("netflix")) return ("Netflix", "netflix");
        if (id.Contains("twitch")) return ("Twitch", "twitch");
        if (id.Contains("soundcloud")) return ("SoundCloud", "soundcloud");
        if (id.Contains("apple") || id.Contains("itunes")) return ("Apple Music", "apple");
        if (id.Contains("chrome")) return ("Chrome", "chrome");
        if (id.Contains("msedge") || id.Contains("edge")) return ("Edge", "browser");
        if (id.Contains("firefox")) return ("Firefox", "browser");
        if (id.Contains("brave")) return ("Brave", "browser");
        if (id.Contains("opera")) return ("Opera", "browser");
        if (id.Contains("mpc") || id.Contains("mpv") || id.Contains("potplayer")) return ("Video Player", "video");

        string clean = appId;
        int bang = clean.LastIndexOf('!');
        if (bang >= 0 && bang + 1 < clean.Length) clean = clean[(bang + 1)..];
        int slash = clean.LastIndexOfAny(new[] { '\\', '/' });
        if (slash >= 0 && slash + 1 < clean.Length) clean = clean[(slash + 1)..];
        if (clean.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) clean = clean[..^4];
        if (string.IsNullOrWhiteSpace(clean)) clean = "Media";
        return (clean, "media");
    }

    private static async Task<(string? Base64, string Hash)> ReadThumbnailAsync(IRandomAccessStreamReference? thumbRef)
    {
        if (thumbRef == null) return (null, "");
        try
        {
            using var stream = await thumbRef.OpenReadAsync();
            if (stream.Size == 0 || stream.Size > 512 * 1024) return (null, "");

            using var netStream = stream.AsStreamForRead();
            using var ms = new MemoryStream();
            await netStream.CopyToAsync(ms);
            var raw = ms.ToArray();

            byte[] compact = ResizeToJpeg(raw, 96);
            string b64 = Convert.ToBase64String(compact);
            string hash = Convert.ToHexString(SHA256.HashData(compact))[..12];
            return (b64, hash);
        }
        catch
        {
            return (null, "");
        }
    }

    private static byte[] ResizeToJpeg(byte[] inputBytes, int maxDim)
    {
        try
        {
            using var srcMs = new MemoryStream(inputBytes);
            using var img = System.Drawing.Image.FromStream(srcMs);
            int w = img.Width;
            int h = img.Height;
            if (w <= 0 || h <= 0) return inputBytes;
            double scale = Math.Min(1.0, (double)maxDim / Math.Max(w, h));
            int nw = Math.Max(1, (int)Math.Round(w * scale));
            int nh = Math.Max(1, (int)Math.Round(h * scale));

            using var bmp = new System.Drawing.Bitmap(nw, nh);
            using (var g = System.Drawing.Graphics.FromImage(bmp))
            {
                g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                g.DrawImage(img, 0, 0, nw, nh);
            }
            using var outMs = new MemoryStream();
            bmp.Save(outMs, System.Drawing.Imaging.ImageFormat.Jpeg);
            return outMs.ToArray();
        }
        catch
        {
            return inputBytes;
        }
    }

    private const byte VK_MEDIA_NEXT_TRACK = 0xB0;
    private const byte VK_MEDIA_PREV_TRACK = 0xB1;
    private const byte VK_MEDIA_PLAY_PAUSE = 0xB3;
    private const uint KEYEVENTF_KEYUP = 0x0002;

    [DllImport("user32.dll")]
    private static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);

    private static void SendMediaKey(byte vk)
    {
        keybd_event(vk, 0, 0, UIntPtr.Zero);
        keybd_event(vk, 0, KEYEVENTF_KEYUP, UIntPtr.Zero);
    }
}
