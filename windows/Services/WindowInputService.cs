using System.Drawing;
using System.Runtime.InteropServices;

namespace AudioHub.Services;

/// <summary>
/// Controls a specific media app window (YouTube/Chrome, VLC, Netflix, Spotify, etc.) or desktop
/// from the phone: focus window, send video hotkeys (F fullscreen, C captions, Space, Left/Right, Esc),
/// type Unicode text, direct touch-to-coordinate clicks/drags/scrolls, and laptop-style touchpad mouse input.
/// </summary>
public static class WindowInputService
{
    private static readonly object InputLock = new();

    public sealed record WindowTarget(
        string SessionId,
        string App,
        string AppId,
        string MixerId,
        string Title,
        string Mode);

    public static void SendWindowKey(WindowTarget target, string rawKey)
    {
        if (string.IsNullOrWhiteSpace(rawKey)) return;
        lock (InputLock)
        {
            var (hwnd, _) = WindowVideoStreamer.ResolveWindowForInput(
                target.SessionId, target.App, target.AppId, target.MixerId, target.Title, screenMode: false);
            if (hwnd != IntPtr.Zero) FocusWindow(hwnd);

            string key = rawKey.Trim().ToUpperInvariant();
            if (key == "FOCUS") return;

            if (key == "UPSCALE")
            {
                StreamDeckService.SendHotkeyCombo("ALT+SHIFT+U");
                return;
            }
            if (key == "UPSCALE_OVERLAY")
            {
                StreamDeckService.SendHotkeyCombo("ALT+SHIFT+S");
                return;
            }
            if (key.Contains('+'))
            {
                StreamDeckService.SendHotkeyCombo(key);
                return;
            }

            if (key == "FULLSCREEN") key = "F";
            else if (key == "CAPTIONS")
            {
                bool isVlc = target.App.Contains("vlc", StringComparison.OrdinalIgnoreCase)
                    || target.AppId.Contains("vlc", StringComparison.OrdinalIgnoreCase);
                key = isVlc ? "V" : "C";
            }

            ushort vk = ResolveVirtualKey(key);
            if (vk == 0) return;
            TapVirtualKey(vk);
        }
    }

    public static void SendWindowText(WindowTarget target, string text)
    {
        if (string.IsNullOrEmpty(text)) return;
        lock (InputLock)
        {
            var (hwnd, _) = WindowVideoStreamer.ResolveWindowForInput(
                target.SessionId, target.App, target.AppId, target.MixerId, target.Title, screenMode: false);
            if (hwnd != IntPtr.Zero) FocusWindow(hwnd);

            var inputs = new List<INPUT>(text.Length * 2);
            foreach (char ch in text)
            {
                if (ch == '\r') continue;
                if (ch == '\n')
                {
                    inputs.Add(KeyInput(0x0D, 0, false));
                    inputs.Add(KeyInput(0x0D, 0, true));
                    continue;
                }
                inputs.Add(UnicodeInput(ch, false));
                inputs.Add(UnicodeInput(ch, true));
            }
            if (inputs.Count > 0)
            {
                var arr = inputs.ToArray();
                SendInput((uint)arr.Length, arr, Marshal.SizeOf<INPUT>());
            }
        }
    }

    public static void SendDirectTouch(
        WindowTarget target,
        string action,
        double nx,
        double ny,
        string button = "left",
        int scrollDelta = 0)
    {
        lock (InputLock)
        {
            bool screenMode = target.Mode.Equals("screen", StringComparison.OrdinalIgnoreCase);
            var (hwnd, bounds) = WindowVideoStreamer.ResolveWindowForInput(
                target.SessionId, target.App, target.AppId, target.MixerId, target.Title, screenMode);

            if (hwnd != IntPtr.Zero && action is "touch_click" or "touch_down")
            {
                FocusWindow(hwnd);
                // Re-query bounds if restoring from minimized moved the window
                if (!screenMode)
                {
                    var fresh = WindowVideoStreamer.ResolveWindowForInput(
                        target.SessionId, target.App, target.AppId, target.MixerId, target.Title, false);
                    if (fresh.Bounds.Width > 32 && fresh.Bounds.Height > 32) bounds = fresh.Bounds;
                }
            }

            if (bounds.Width <= 0 || bounds.Height <= 0) return;

            double cx = Math.Clamp(nx, 0.0, 1.0);
            double cy = Math.Clamp(ny, 0.0, 1.0);
            int screenX = bounds.Left + (int)Math.Round(cx * Math.Max(1, bounds.Width - 1));
            int screenY = bounds.Top + (int)Math.Round(cy * Math.Max(1, bounds.Height - 1));

            MoveAbsolute(screenX, screenY);

            switch (action)
            {
                case "touch_click":
                    if (button.Equals("right", StringComparison.OrdinalIgnoreCase))
                    {
                        MouseFlag(MOUSEEVENTF_RIGHTDOWN);
                        MouseFlag(MOUSEEVENTF_RIGHTUP);
                    }
                    else if (button.Equals("double", StringComparison.OrdinalIgnoreCase))
                    {
                        MouseFlag(MOUSEEVENTF_LEFTDOWN);
                        MouseFlag(MOUSEEVENTF_LEFTUP);
                        Thread.Sleep(45);
                        MouseFlag(MOUSEEVENTF_LEFTDOWN);
                        MouseFlag(MOUSEEVENTF_LEFTUP);
                    }
                    else
                    {
                        MouseFlag(MOUSEEVENTF_LEFTDOWN);
                        MouseFlag(MOUSEEVENTF_LEFTUP);
                    }
                    break;
                case "touch_down":
                    MouseFlag(MOUSEEVENTF_LEFTDOWN);
                    break;
                case "touch_move":
                    // Cursor already moved via MoveAbsolute
                    break;
                case "touch_up":
                    MouseFlag(MOUSEEVENTF_LEFTUP);
                    break;
                case "mouse_scroll":
                    if (scrollDelta != 0) SendWheel(scrollDelta);
                    break;
            }
        }
    }

    public static void SendTouchpadMove(int dx, int dy)
    {
        if (dx == 0 && dy == 0) return;
        lock (InputLock)
        {
            var input = new INPUT
            {
                type = INPUT_MOUSE,
                u = new InputUnion
                {
                    mi = new MOUSEINPUT
                    {
                        dx = dx,
                        dy = dy,
                        dwFlags = MOUSEEVENTF_MOVE
                    }
                }
            };
            var arr = new[] { input };
            SendInput(1, arr, Marshal.SizeOf<INPUT>());
        }
    }

    public static void SendTouchpadClick(string button)
    {
        lock (InputLock)
        {
            if (button.Equals("right", StringComparison.OrdinalIgnoreCase))
            {
                MouseFlag(MOUSEEVENTF_RIGHTDOWN);
                MouseFlag(MOUSEEVENTF_RIGHTUP);
            }
            else if (button.Equals("double", StringComparison.OrdinalIgnoreCase))
            {
                MouseFlag(MOUSEEVENTF_LEFTDOWN);
                MouseFlag(MOUSEEVENTF_LEFTUP);
                Thread.Sleep(45);
                MouseFlag(MOUSEEVENTF_LEFTDOWN);
                MouseFlag(MOUSEEVENTF_LEFTUP);
            }
            else
            {
                MouseFlag(MOUSEEVENTF_LEFTDOWN);
                MouseFlag(MOUSEEVENTF_LEFTUP);
            }
        }
    }

    public static void SendTouchpadScroll(int delta)
    {
        if (delta == 0) return;
        lock (InputLock) SendWheel(delta);
    }

    private static void FocusWindow(IntPtr hwnd)
    {
        try
        {
            if (IsIconic(hwnd)) ShowWindow(hwnd, SW_RESTORE);
            if (GetForegroundWindow() == hwnd) return;

            IntPtr fg = GetForegroundWindow();
            uint fgThread = fg != IntPtr.Zero ? GetWindowThreadProcessId(fg, out _) : 0;
            uint targetThread = GetWindowThreadProcessId(hwnd, out _);
            uint curThread = GetCurrentThreadId();

            bool attachedFg = fgThread != 0 && fgThread != curThread && AttachThreadInput(curThread, fgThread, true);
            bool attachedTgt = targetThread != 0 && targetThread != curThread && AttachThreadInput(curThread, targetThread, true);
            try
            {
                BringWindowToTop(hwnd);
                SetForegroundWindow(hwnd);
            }
            finally
            {
                if (attachedTgt) AttachThreadInput(curThread, targetThread, false);
                if (attachedFg) AttachThreadInput(curThread, fgThread, false);
            }
            Thread.Sleep(30);
        }
        catch { }
    }

    private static void MoveAbsolute(int screenX, int screenY)
    {
        int vx = GetSystemMetrics(SM_XVIRTUALSCREEN);
        int vy = GetSystemMetrics(SM_YVIRTUALSCREEN);
        int vw = Math.Max(1, GetSystemMetrics(SM_CXVIRTUALSCREEN));
        int vh = Math.Max(1, GetSystemMetrics(SM_CYVIRTUALSCREEN));

        int absX = (int)Math.Round(((screenX - vx) * 65535.0) / Math.Max(1, vw - 1));
        int absY = (int)Math.Round(((screenY - vy) * 65535.0) / Math.Max(1, vh - 1));

        var input = new INPUT
        {
            type = INPUT_MOUSE,
            u = new InputUnion
            {
                mi = new MOUSEINPUT
                {
                    dx = Math.Clamp(absX, 0, 65535),
                    dy = Math.Clamp(absY, 0, 65535),
                    dwFlags = MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK
                }
            }
        };
        var arr = new[] { input };
        SendInput(1, arr, Marshal.SizeOf<INPUT>());
    }

    private static void MouseFlag(uint flags)
    {
        var input = new INPUT
        {
            type = INPUT_MOUSE,
            u = new InputUnion { mi = new MOUSEINPUT { dwFlags = flags } }
        };
        var arr = new[] { input };
        SendInput(1, arr, Marshal.SizeOf<INPUT>());
    }

    private static void SendWheel(int delta)
    {
        var input = new INPUT
        {
            type = INPUT_MOUSE,
            u = new InputUnion
            {
                mi = new MOUSEINPUT
                {
                    mouseData = unchecked((uint)delta),
                    dwFlags = MOUSEEVENTF_WHEEL
                }
            }
        };
        var arr = new[] { input };
        SendInput(1, arr, Marshal.SizeOf<INPUT>());
    }

    private static void TapVirtualKey(ushort vk)
    {
        var arr = new[] { KeyInput(vk, 0, false), KeyInput(vk, 0, true) };
        SendInput(2, arr, Marshal.SizeOf<INPUT>());
    }

    private static INPUT KeyInput(ushort vk, ushort scan, bool keyUp) => new()
    {
        type = INPUT_KEYBOARD,
        u = new InputUnion
        {
            ki = new KEYBDINPUT
            {
                wVk = vk,
                wScan = scan,
                dwFlags = (keyUp ? KEYEVENTF_KEYUP : 0u) | (IsExtendedKey(vk) ? KEYEVENTF_EXTENDEDKEY : 0u)
            }
        }
    };

    private static INPUT UnicodeInput(char ch, bool keyUp) => new()
    {
        type = INPUT_KEYBOARD,
        u = new InputUnion
        {
            ki = new KEYBDINPUT
            {
                wVk = 0,
                wScan = ch,
                dwFlags = KEYEVENTF_UNICODE | (keyUp ? KEYEVENTF_KEYUP : 0u)
            }
        }
    };

    private static bool IsExtendedKey(ushort vk) =>
        vk is 0x25 or 0x26 or 0x27 or 0x28 or 0x21 or 0x22 or 0x23 or 0x24 or 0x2E;

    private static ushort ResolveVirtualKey(string token) => token switch
    {
        "SPACE" => 0x20,
        "ESC" or "ESCAPE" => 0x1B,
        "ENTER" or "RETURN" => 0x0D,
        "BACK" or "BACKSPACE" => 0x08,
        "TAB" => 0x09,
        "LEFT" => 0x25,
        "UP" => 0x26,
        "RIGHT" => 0x27,
        "DOWN" => 0x28,
        "DEL" or "DELETE" => 0x2E,
        "F11" => 0x7A,
        _ when token.Length == 1 && token[0] is >= 'A' and <= 'Z' => token[0],
        _ when token.Length == 1 && token[0] is >= '0' and <= '9' => token[0],
        _ => 0
    };

    private const uint INPUT_MOUSE = 0;
    private const uint INPUT_KEYBOARD = 1;
    private const uint KEYEVENTF_EXTENDEDKEY = 0x0001;
    private const uint KEYEVENTF_KEYUP = 0x0002;
    private const uint KEYEVENTF_UNICODE = 0x0004;
    private const uint MOUSEEVENTF_MOVE = 0x0001;
    private const uint MOUSEEVENTF_LEFTDOWN = 0x0002;
    private const uint MOUSEEVENTF_LEFTUP = 0x0004;
    private const uint MOUSEEVENTF_RIGHTDOWN = 0x0008;
    private const uint MOUSEEVENTF_RIGHTUP = 0x0010;
    private const uint MOUSEEVENTF_WHEEL = 0x0800;
    private const uint MOUSEEVENTF_VIRTUALDESK = 0x4000;
    private const uint MOUSEEVENTF_ABSOLUTE = 0x8000;
    private const int SW_RESTORE = 9;
    private const int SM_XVIRTUALSCREEN = 76;
    private const int SM_YVIRTUALSCREEN = 77;
    private const int SM_CXVIRTUALSCREEN = 78;
    private const int SM_CYVIRTUALSCREEN = 79;

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT { public uint type; public InputUnion u; }

    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public MOUSEINPUT mi;
        [FieldOffset(0)] public KEYBDINPUT ki;
        [FieldOffset(0)] public HARDWAREINPUT hi;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MOUSEINPUT
    {
        public int dx;
        public int dy;
        public uint mouseData;
        public uint dwFlags;
        public uint time;
        public IntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct KEYBDINPUT
    {
        public ushort wVk;
        public ushort wScan;
        public uint dwFlags;
        public uint time;
        public IntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct HARDWAREINPUT
    {
        public uint uMsg;
        public ushort wParamL;
        public ushort wParamH;
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

    [DllImport("user32.dll")]
    private static extern int GetSystemMetrics(int nIndex);

    [DllImport("user32.dll")]
    private static extern IntPtr GetForegroundWindow();

    [DllImport("user32.dll")]
    private static extern bool SetForegroundWindow(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool BringWindowToTop(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool IsIconic(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

    [DllImport("user32.dll")]
    private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);

    [DllImport("kernel32.dll")]
    private static extern uint GetCurrentThreadId();

    [DllImport("user32.dll")]
    private static extern bool AttachThreadInput(uint idAttach, uint idAttachTo, bool fAttach);
}
