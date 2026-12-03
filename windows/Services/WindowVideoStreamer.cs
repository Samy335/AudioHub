using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;

namespace AudioHub.Services;

/// <summary>
/// Captures a specific media app window (Chrome/Edge/Firefox YouTube, VLC, MPV, Spotify, etc.)
/// or full monitor and streams low-latency JPEG frames over an authenticated TCP port 5530 ("BAV1") socket.
/// Runs with zero CPU overhead when no client is watching.
/// </summary>
public static class WindowVideoStreamer
{
    private sealed record StreamRequest(
        string SessionId,
        string App,
        string AppId,
        string MixerId,
        string Title,
        string Mode,
        int MaxWidth,
        int Quality,
        int Fps);

    private sealed record WindowCandidate(
        IntPtr Hwnd,
        string Title,
        string ProcessName,
        Rectangle Bounds,
        bool Minimized,
        int Score);

    private static readonly ImageCodecInfo? JpegCodec =
        ImageCodecInfo.GetImageEncoders().FirstOrDefault(c => c.FormatID == ImageFormat.Jpeg.Guid);

    /// <summary>
    /// Resolves the target media app window handle and exact screen bounds (or full monitor bounds
    /// in screen mode) for remote keyboard, fullscreen, and direct touch-to-click input.
    /// </summary>
    public static (IntPtr Hwnd, Rectangle Bounds) ResolveWindowForInput(
        string sessionId, string app, string appId, string mixerId, string title, bool screenMode = false)
    {
        var req = new StreamRequest(sessionId, app, appId, mixerId, title, screenMode ? "screen" : "window", 960, 68, 24);
        IntPtr hwnd = FindTargetWindow(req);
        if (screenMode)
        {
            var scr = hwnd != IntPtr.Zero && IsWindow(hwnd)
                ? System.Windows.Forms.Screen.FromHandle(hwnd)
                : System.Windows.Forms.Screen.PrimaryScreen;
            return (hwnd, scr?.Bounds ?? new Rectangle(0, 0, 1920, 1080));
        }

        if (hwnd != IntPtr.Zero && IsWindow(hwnd))
        {
            var bounds = GetWindowBounds(hwnd);
            return (hwnd, bounds);
        }

        var primary = System.Windows.Forms.Screen.PrimaryScreen?.Bounds ?? new Rectangle(0, 0, 1920, 1080);
        return (IntPtr.Zero, primary);
    }

    public static async Task StreamAsync(NetworkStream stream, CancellationToken ct)
    {
        // Read [uint16_LE jsonLen][UTF-8 JSON request]
        var lenBuf = new byte[2];
        if (!await ReadExactAsync(stream, lenBuf, ct)) return;
        int jsonLen = BitConverter.ToUInt16(lenBuf, 0);
        if (jsonLen <= 0 || jsonLen > 8192) return;

        var jsonBuf = new byte[jsonLen];
        if (!await ReadExactAsync(stream, jsonBuf, ct)) return;

        var req = ParseRequest(Encoding.UTF8.GetString(jsonBuf));
        int targetFrameMs = Math.Clamp(1000 / Math.Clamp(req.Fps, 10, 30), 33, 100);
        int maxWidth = Math.Clamp(req.MaxWidth, 480, 1920);
        long quality = Math.Clamp(req.Quality, 40, 90);

        using var encParams = new EncoderParameters(1);
        encParams.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, quality);

        using var jpegMs = new MemoryStream(128 * 1024);
        var frameHeader = new byte[9];
        Bitmap? captureBmp = null;
        Bitmap? scaledBmp = null;
        int capW = 0, capH = 0, outW = 0, outH = 0;

        IntPtr targetHwnd = IntPtr.Zero;
        DateTime lastResolveUtc = DateTime.MinValue;
        DateTime lastStatusSentUtc = DateTime.MinValue;
        bool useScreenFallback = false;

        try
        {
            var sw = new System.Diagnostics.Stopwatch();
            while (!ct.IsCancellationRequested)
            {
                sw.Restart();

                bool screenMode = req.Mode.Equals("screen", StringComparison.OrdinalIgnoreCase);

                if (!screenMode && (targetHwnd == IntPtr.Zero || !IsWindow(targetHwnd)
                    || (DateTime.UtcNow - lastResolveUtc).TotalMilliseconds >= 1500))
                {
                    targetHwnd = FindTargetWindow(req);
                    lastResolveUtc = DateTime.UtcNow;
                    useScreenFallback = false;
                }

                Rectangle srcRect;
                bool captureFullScreen = screenMode;
                bool isWindowCapture = false;

                if (!screenMode)
                {
                    if (targetHwnd == IntPtr.Zero || !IsWindow(targetHwnd))
                    {
                        if ((DateTime.UtcNow - lastStatusSentUtc).TotalMilliseconds >= 900)
                        {
                            await SendStatusAsync(stream, "APP WINDOW NOT FOUND — TAP [SCREEN] TO STREAM FULL MONITOR", ct);
                            lastStatusSentUtc = DateTime.UtcNow;
                        }
                        await Task.Delay(350, ct);
                        continue;
                    }

                    if (IsIconic(targetHwnd))
                    {
                        if ((DateTime.UtcNow - lastStatusSentUtc).TotalMilliseconds >= 900)
                        {
                            await SendStatusAsync(stream, "WINDOW MINIMIZED ON PC — RESTORE IT OR TAP [SCREEN]", ct);
                            lastStatusSentUtc = DateTime.UtcNow;
                        }
                        await Task.Delay(350, ct);
                        continue;
                    }

                    srcRect = GetWindowBounds(targetHwnd);
                    if (srcRect.Width < 64 || srcRect.Height < 64)
                    {
                        await Task.Delay(250, ct);
                        continue;
                    }
                    isWindowCapture = true;
                }
                else
                {
                    var scr = targetHwnd != IntPtr.Zero && IsWindow(targetHwnd)
                        ? System.Windows.Forms.Screen.FromHandle(targetHwnd)
                        : System.Windows.Forms.Screen.PrimaryScreen;
                    srcRect = scr?.Bounds ?? new Rectangle(0, 0, 1920, 1080);
                }

                // Allocate / resize capture buffer only when source dimensions change.
                if (captureBmp == null || capW != srcRect.Width || capH != srcRect.Height)
                {
                    captureBmp?.Dispose();
                    capW = srcRect.Width;
                    capH = srcRect.Height;
                    captureBmp = new Bitmap(capW, capH, PixelFormat.Format24bppRgb);
                }

                bool captured = false;
                if (isWindowCapture && !useScreenFallback)
                {
                    captured = CaptureWindowViaPrintWindow(targetHwnd, captureBmp);
                    if (captured && LooksAllBlack(captureBmp))
                    {
                        useScreenFallback = true;
                        captured = false;
                    }
                }

                if (!captured)
                {
                    captured = CaptureScreenRegion(srcRect, captureBmp);
                }

                if (!captured)
                {
                    await Task.Delay(150, ct);
                    continue;
                }

                // Compute aspect-preserving output dimensions capped to maxWidth (even dims).
                double scale = Math.Min(1.0, (double)maxWidth / capW);
                int nw = Math.Max(64, ((int)Math.Round(capW * scale)) & ~1);
                int nh = Math.Max(64, ((int)Math.Round(capH * scale)) & ~1);

                Bitmap toEncode;
                if (nw == capW && nh == capH)
                {
                    toEncode = captureBmp;
                }
                else
                {
                    if (scaledBmp == null || outW != nw || outH != nh)
                    {
                        scaledBmp?.Dispose();
                        outW = nw;
                        outH = nh;
                        scaledBmp = new Bitmap(outW, outH, PixelFormat.Format24bppRgb);
                    }
                    using (var g = Graphics.FromImage(scaledBmp))
                    {
                        g.CompositingMode = CompositingMode.SourceCopy;
                        g.CompositingQuality = CompositingQuality.HighSpeed;
                        g.InterpolationMode = InterpolationMode.Bilinear;
                        g.PixelOffsetMode = PixelOffsetMode.Half;
                        g.DrawImage(captureBmp, 0, 0, outW, outH);
                    }
                    toEncode = scaledBmp;
                }

                jpegMs.SetLength(0);
                if (JpegCodec != null)
                    toEncode.Save(jpegMs, JpegCodec, encParams);
                else
                    toEncode.Save(jpegMs, ImageFormat.Jpeg);

                int jpegLen = (int)jpegMs.Length;
                if (jpegLen <= 0) continue;

                BitConverter.TryWriteBytes(frameHeader.AsSpan(0, 4), (uint)jpegLen);
                BitConverter.TryWriteBytes(frameHeader.AsSpan(4, 2), (ushort)toEncode.Width);
                BitConverter.TryWriteBytes(frameHeader.AsSpan(6, 2), (ushort)toEncode.Height);
                frameHeader[8] = captureFullScreen ? (byte)1 : (byte)0;

                await stream.WriteAsync(frameHeader, ct);
                if (jpegMs.TryGetBuffer(out ArraySegment<byte> seg))
                {
                    await stream.WriteAsync(seg.Array.AsMemory(seg.Offset, jpegLen), ct);
                }
                else
                {
                    await stream.WriteAsync(jpegMs.ToArray(), ct);
                }

                int elapsed = (int)sw.ElapsedMilliseconds;
                int sleepMs = targetFrameMs - elapsed;
                if (sleepMs > 1) await Task.Delay(sleepMs, ct);
            }
        }
        catch (OperationCanceledException) { }
        catch (Exception ex) when (ex is IOException or SocketException or ObjectDisposedException) { }
        finally
        {
            captureBmp?.Dispose();
            scaledBmp?.Dispose();
        }
    }

    private static async Task SendStatusAsync(NetworkStream stream, string message, CancellationToken ct)
    {
        var msgBytes = Encoding.UTF8.GetBytes(message);
        int msgLen = Math.Min(msgBytes.Length, 512);
        var hdr = new byte[9 + 2];
        // jpegLen = 0 signals a text status packet
        BitConverter.TryWriteBytes(hdr.AsSpan(9, 2), (ushort)msgLen);
        await stream.WriteAsync(hdr, ct);
        await stream.WriteAsync(msgBytes.AsMemory(0, msgLen), ct);
    }

    private static StreamRequest ParseRequest(string json)
    {
        try
        {
            using var doc = JsonDocument.Parse(json);
            var r = doc.RootElement;
            return new StreamRequest(
                SessionId: r.TryGetProperty("id", out var a) ? (a.GetString() ?? "") : "",
                App: r.TryGetProperty("app", out var b) ? (b.GetString() ?? "") : "",
                AppId: r.TryGetProperty("appId", out var c) ? (c.GetString() ?? "") : "",
                MixerId: r.TryGetProperty("mixerId", out var d) ? (d.GetString() ?? "") : "",
                Title: r.TryGetProperty("title", out var e) ? (e.GetString() ?? "") : "",
                Mode: r.TryGetProperty("mode", out var f) ? (f.GetString() ?? "window") : "window",
                MaxWidth: r.TryGetProperty("maxWidth", out var g) ? g.GetInt32() : 960,
                Quality: r.TryGetProperty("quality", out var h) ? h.GetInt32() : 68,
                Fps: r.TryGetProperty("fps", out var i) ? i.GetInt32() : 24);
        }
        catch
        {
            return new StreamRequest("", "", "", "", "", "screen", 960, 68, 24);
        }
    }

    private static IntPtr FindTargetWindow(StreamRequest req)
    {
        string wantedTitle = (req.Title ?? "").Trim().ToLowerInvariant();
        string wantedTitleShort = wantedTitle.Length > 18 ? wantedTitle[..18] : wantedTitle;
        string wantedMixer = (req.MixerId ?? "").Trim().ToLowerInvariant();
        string wantedApp = (req.App ?? "").Trim().ToLowerInvariant();
        string wantedAppId = CleanExeName(req.AppId);
        string wantedSess = CleanExeName(req.SessionId);

        var candidates = new List<WindowCandidate>();
        var ownPid = (uint)Environment.ProcessId;

        EnumWindows((hwnd, _) =>
        {
            if (!IsWindowVisible(hwnd)) return true;
            if (IsCloaked(hwnd)) return true;

            GetWindowThreadProcessId(hwnd, out uint pid);
            if (pid == 0 || pid == ownPid) return true;

            int len = GetWindowTextLength(hwnd);
            if (len <= 0) return true;

            var sb = new StringBuilder(len + 1);
            GetWindowText(hwnd, sb, sb.Capacity);
            string title = sb.ToString().Trim();
            if (title.Length == 0) return true;

            bool minimized = IsIconic(hwnd);
            Rectangle bounds = minimized ? Rectangle.Empty : GetWindowBounds(hwnd);
            if (!minimized && (bounds.Width < 160 || bounds.Height < 100)) return true;

            string procName = "";
            try
            {
                using var proc = System.Diagnostics.Process.GetProcessById((int)pid);
                procName = proc.ProcessName.ToLowerInvariant();
            }
            catch { return true; }

            string lowTitle = title.ToLowerInvariant();
            int score = 0;

            // 1. Direct media title match in window title (nails exact browser tab/window!).
            if (wantedTitle.Length >= 4 && lowTitle.Contains(wantedTitle)) score += 240;
            else if (wantedTitleShort.Length >= 5 && lowTitle.Contains(wantedTitleShort)) score += 150;

            // 2. Process name match against resolved mixerId / AUMID / sessionId.
            if (wantedMixer.Length >= 2 && procName == wantedMixer) score += 100;
            else if (wantedAppId.Length >= 2 && (procName == wantedAppId || procName.Contains(wantedAppId) || wantedAppId.Contains(procName))) score += 80;
            else if (wantedSess.Length >= 2 && (procName == wantedSess || wantedSess.Contains(procName))) score += 70;

            // 3. App display name match in title or process (e.g. "YouTube", "VLC", "Spotify", "Netflix").
            if (wantedApp.Length >= 3)
            {
                if (lowTitle.Contains(wantedApp)) score += 55;
                if (procName.Contains(wantedApp.Replace(" ", ""))) score += 45;
            }

            if (score <= 0) return true;

            if (minimized) score -= 80;
            else score += 20;

            candidates.Add(new WindowCandidate(hwnd, title, procName, bounds, minimized, score));
            return true;
        }, IntPtr.Zero);

        if (candidates.Count == 0) return IntPtr.Zero;

        var best = candidates
            .OrderByDescending(c => c.Score)
            .ThenByDescending(c => (long)c.Bounds.Width * c.Bounds.Height)
            .First();

        return best.Hwnd;
    }

    private static string CleanExeName(string raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return "";
        string s = raw.Trim().ToLowerInvariant();
        int hash = s.IndexOf('#');
        if (hash >= 0) s = s[..hash];
        int bang = s.LastIndexOf('!');
        if (bang >= 0 && bang + 1 < s.Length) s = s[(bang + 1)..];
        int slash = s.LastIndexOfAny(new[] { '\\', '/' });
        if (slash >= 0 && slash + 1 < s.Length) s = s[(slash + 1)..];
        if (s.EndsWith(".exe")) s = s[..^4];
        return s;
    }

    private static bool CaptureWindowViaPrintWindow(IntPtr hwnd, Bitmap target)
    {
        try
        {
            using var g = Graphics.FromImage(target);
            IntPtr hdc = g.GetHdc();
            try
            {
                // PW_RENDERFULLCONTENT (2) captures hardware-accelerated Chrome/Edge/VLC/WPF windows via DWM.
                return PrintWindow(hwnd, hdc, PW_RENDERFULLCONTENT);
            }
            finally
            {
                g.ReleaseHdc(hdc);
            }
        }
        catch
        {
            return false;
        }
    }

    private static bool CaptureScreenRegion(Rectangle rect, Bitmap target)
    {
        try
        {
            using var g = Graphics.FromImage(target);
            g.CopyFromScreen(rect.Left, rect.Top, 0, 0, new Size(rect.Width, rect.Height), CopyPixelOperation.SourceCopy);
            return true;
        }
        catch
        {
            return false;
        }
    }

    private static bool LooksAllBlack(Bitmap bmp)
    {
        int w = bmp.Width;
        int h = bmp.Height;
        if (w < 8 || h < 8) return true;
        // Sample 9 interior points (fast O(1) check)
        for (int iy = 1; iy <= 3; iy++)
        {
            int y = h * iy / 4;
            for (int ix = 1; ix <= 3; ix++)
            {
                int x = w * ix / 4;
                var c = bmp.GetPixel(x, y);
                if (c.R > 6 || c.G > 6 || c.B > 6) return false;
            }
        }
        return true;
    }

    private static Rectangle GetWindowBounds(IntPtr hwnd)
    {
        if (DwmGetWindowAttribute(hwnd, DWMWA_EXTENDED_FRAME_BOUNDS, out RECT dwmRect, Marshal.SizeOf<RECT>()) == 0)
        {
            int w = dwmRect.Right - dwmRect.Left;
            int h = dwmRect.Bottom - dwmRect.Top;
            if (w > 0 && h > 0) return new Rectangle(dwmRect.Left, dwmRect.Top, w, h);
        }
        if (GetWindowRect(hwnd, out RECT r))
        {
            int w = r.Right - r.Left;
            int h = r.Bottom - r.Top;
            if (w > 0 && h > 0) return new Rectangle(r.Left, r.Top, w, h);
        }
        return Rectangle.Empty;
    }

    private static bool IsCloaked(IntPtr hwnd)
    {
        if (DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED, out int cloaked, sizeof(int)) == 0)
            return cloaked != 0;
        return false;
    }

    private static async Task<bool> ReadExactAsync(NetworkStream stream, byte[] buffer, CancellationToken ct)
    {
        int got = 0;
        while (got < buffer.Length)
        {
            int n = await stream.ReadAsync(buffer.AsMemory(got, buffer.Length - got), ct);
            if (n <= 0) return false;
            got += n;
        }
        return true;
    }

    private const uint PW_RENDERFULLCONTENT = 0x00000002;
    private const int DWMWA_EXTENDED_FRAME_BOUNDS = 9;
    private const int DWMWA_CLOAKED = 14;

    private delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);

    [StructLayout(LayoutKind.Sequential)]
    private struct RECT { public int Left, Top, Right, Bottom; }

    [DllImport("user32.dll")]
    private static extern bool EnumWindows(EnumWindowsProc lpEnumFunc, IntPtr lParam);

    [DllImport("user32.dll")]
    private static extern bool IsWindow(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool IsWindowVisible(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool IsIconic(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern int GetWindowTextLength(IntPtr hWnd);

    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    private static extern int GetWindowText(IntPtr hWnd, StringBuilder lpString, int nMaxCount);

    [DllImport("user32.dll")]
    private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);

    [DllImport("user32.dll")]
    private static extern bool GetWindowRect(IntPtr hWnd, out RECT lpRect);

    [DllImport("user32.dll")]
    private static extern bool PrintWindow(IntPtr hwnd, IntPtr hdcBlt, uint nFlags);

    [DllImport("dwmapi.dll")]
    private static extern int DwmGetWindowAttribute(IntPtr hwnd, int dwAttribute, out RECT pvAttribute, int cbAttribute);

    [DllImport("dwmapi.dll")]
    private static extern int DwmGetWindowAttribute(IntPtr hwnd, int dwAttribute, out int pvAttribute, int cbAttribute);
}
