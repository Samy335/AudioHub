using System.Diagnostics;
using System.Runtime.InteropServices;

namespace AudioHub.Services;

public sealed class DeckButton
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N")[..8];
    public string Label { get; set; } = "SHORTCUT";
    /// <summary>"hotkey", "app", or "url"</summary>
    public string Type { get; set; } = "hotkey";
    /// <summary>Hotkey combo (e.g. "CTRL+SHIFT+M"), exe/command path, or URL.</summary>
    public string Value { get; set; } = "";
    /// <summary>Retro accent: "green", "amber", "red", "cyan", "purple"</summary>
    public string Color { get; set; } = "green";
}

/// <summary>
/// Executes Stream Deck custom actions on Windows: global keyboard shortcuts (via Win32 SendInput),
/// launching applications/commands, or opening URLs.
/// </summary>
public static class StreamDeckService
{
    public static List<DeckButton> CreateDefaults() => new()
    {
        new DeckButton { Id = "d1", Label = "SCREENSHOT", Type = "hotkey", Value = "WIN+SHIFT+S", Color = "cyan" },
        new DeckButton { Id = "d2", Label = "DESKTOP", Type = "hotkey", Value = "WIN+D", Color = "green" },
        new DeckButton { Id = "d3", Label = "TASK MGR", Type = "hotkey", Value = "CTRL+SHIFT+ESC", Color = "amber" },
        new DeckButton { Id = "d4", Label = "ALT + TAB", Type = "hotkey", Value = "ALT+TAB", Color = "green" },
        new DeckButton { Id = "d5", Label = "NOTEPAD", Type = "app", Value = "notepad.exe", Color = "purple" },
        new DeckButton { Id = "d6", Label = "YOUTUBE", Type = "url", Value = "https://youtube.com", Color = "red" }
    };

    public static void Execute(DeckButton button)
    {
        try
        {
            switch (button.Type.ToLowerInvariant())
            {
                case "hotkey":
                    SendHotkeyCombo(button.Value);
                    break;
                case "url":
                    if (button.Value.StartsWith("http://", StringComparison.OrdinalIgnoreCase)
                        || button.Value.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
                    {
                        Process.Start(new ProcessStartInfo(button.Value) { UseShellExecute = true });
                    }
                    break;
                case "app":
                    if (!string.IsNullOrWhiteSpace(button.Value))
                    {
                        Process.Start(new ProcessStartInfo(button.Value.Trim()) { UseShellExecute = true });
                    }
                    break;
            }
        }
        catch
        {
            // Best effort only.
        }
    }

    /// <summary>Parses and sends a hotkey combo like "CTRL+SHIFT+M", "WIN+D", "ALT+F4", "F13".</summary>
    public static void SendHotkeyCombo(string combo)
    {
        if (string.IsNullOrWhiteSpace(combo)) return;

        var keys = new List<ushort>();
        foreach (var raw in combo.Split('+', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        {
            ushort vk = ParseVirtualKey(raw);
            if (vk != 0) keys.Add(vk);
        }
        if (keys.Count == 0) return;

        // Press all keys in order, then release in reverse order.
        var inputs = new INPUT[keys.Count * 2];
        for (int i = 0; i < keys.Count; i++)
        {
            inputs[i] = MakeKeyInput(keys[i], keyUp: false);
        }
        for (int i = 0; i < keys.Count; i++)
        {
            inputs[keys.Count + i] = MakeKeyInput(keys[keys.Count - 1 - i], keyUp: true);
        }
        SendInput((uint)inputs.Length, inputs, Marshal.SizeOf<INPUT>());
    }

    private static ushort ParseVirtualKey(string token)
    {
        string t = token.Trim().ToUpperInvariant();
        if (t.Length == 1)
        {
            char c = t[0];
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) return (ushort)c;
        }

        if (t.StartsWith('F') && int.TryParse(t[1..], out int fNum) && fNum is >= 1 and <= 24)
            return (ushort)(0x70 + (fNum - 1));

        return t switch
        {
            "CTRL" or "CONTROL" => 0x11,
            "LCTRL" => 0xA2,
            "RCTRL" => 0xA3,
            "SHIFT" => 0x10,
            "LSHIFT" => 0xA0,
            "RSHIFT" => 0xA1,
            "ALT" or "MENU" => 0x12,
            "WIN" or "LWIN" or "SUPER" => 0x5B,
            "RWIN" => 0x5C,
            "ESC" or "ESCAPE" => 0x1B,
            "TAB" => 0x09,
            "ENTER" or "RETURN" => 0x0D,
            "SPACE" => 0x20,
            "BACKSPACE" or "BKSP" => 0x08,
            "DEL" or "DELETE" => 0x2E,
            "INS" or "INSERT" => 0x2D,
            "HOME" => 0x24,
            "END" => 0x23,
            "PGUP" or "PAGEUP" => 0x21,
            "PGDN" or "PAGEDOWN" => 0x22,
            "UP" => 0x26,
            "DOWN" => 0x28,
            "LEFT" => 0x25,
            "RIGHT" => 0x27,
            "PRTSC" or "PRINTSCREEN" => 0x2C,
            "VOLUP" => 0xAF,
            "VOLDOWN" => 0xAE,
            "VOLMUTE" => 0xAD,
            "PLAY" or "PLAYPAUSE" => 0xB3,
            "NEXT" => 0xB0,
            "PREV" => 0xB1,
            _ => 0
        };
    }

    private const uint INPUT_KEYBOARD = 1;
    private const uint KEYEVENTF_EXTENDEDKEY = 0x0001;
    private const uint KEYEVENTF_KEYUP = 0x0002;

    private static INPUT MakeKeyInput(ushort vk, bool keyUp)
    {
        uint flags = keyUp ? KEYEVENTF_KEYUP : 0;
        if (vk is 0x5B or 0x5C or 0x21 or 0x22 or 0x23 or 0x24 or 0x25 or 0x26 or 0x27 or 0x28 or 0x2D or 0x2E)
            flags |= KEYEVENTF_EXTENDEDKEY;

        return new INPUT
        {
            type = INPUT_KEYBOARD,
            U = new InputUnion
            {
                ki = new KEYBDINPUT { wVk = vk, dwFlags = flags }
            }
        };
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT
    {
        public uint type;
        public InputUnion U;
    }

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
        public int dx, dy;
        public uint mouseData, dwFlags, time;
        public UIntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct KEYBDINPUT
    {
        public ushort wVk, wScan;
        public uint dwFlags, time;
        public UIntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct HARDWAREINPUT
    {
        public uint uMsg;
        public ushort wParamL, wParamH;
    }
}
