using System.IO;
using System.Text.Json;
using Microsoft.Win32;

namespace AudioHub.Services;

/// <summary>User settings, saved in %AppData%\AudioHub\settings.json.</summary>
public sealed class AppSettings
{
    /// <summary>Closing the window hides it to the tray instead of quitting.</summary>
    public bool CloseToTray { get; set; } = true;

    /// <summary>Start listening for phones as soon as the app opens.</summary>
    public bool AutoStartReceiving { get; set; } = true;

    /// <summary>Output device that receives the phone microphone (the virtual cable).</summary>
    public string? MicDeviceId { get; set; }

    /// <summary>Saved Wi-Fi phone audio playback volume (0.0 to 1.0).</summary>
    public float AudioVolume { get; set; } = 0.8f;

    /// <summary>Wi-Fi audio buffering profile: "Low", "Balanced", or "Stable".</summary>
    public string LatencyMode { get; set; } = "Balanced";

    /// <summary>Allow paired phones to lock, sleep, or shut down this PC remotely.</summary>
    public bool AllowRemotePower { get; set; } = true;

    /// <summary>Windows UI design layout preset ("liquid-studio", "studio-hardware", "obsidian-glass", "midnight-acoustic", "neo-cyber", "bento-deck", "pro-console", "zen-split").</summary>
    public string DesignId { get; set; } = "liquid-studio";

    /// <summary>Windows UI color palette id (14 modern dark &amp; light palettes).</summary>
    public string ThemeId { get; set; } = "glacier";

    /// <summary>Liquid Glass intensity: "accent" (Here &amp; There), "full" (Full Glass), or "matte" (Solid Matte).</summary>
    public string GlassMode { get; set; } = "accent";

    /// <summary>Pure black #000000 background for OLED monitors.</summary>
    public bool OledBlack { get; set; }

    /// <summary>Show subtle CRT scanline overlay in the Windows UI.</summary>
    public bool ShowScanlines { get; set; } = false;

    /// <summary>Custom Stream Deck shortcut buttons synced to the phone's DECK tab.</summary>
    public List<DeckButton>? DeckButtons { get; set; }

    /// <summary>Discord RPC credentials (optional — needed for live voice channel member list).</summary>
    public string DiscordClientId { get; set; } = "";
    public string DiscordClientSecret { get; set; } = "";
    public string DiscordAccessToken { get; set; } = "";

    /// <summary>Discord fallback/stream global hotkeys.</summary>
    public string DiscordMuteHotkey { get; set; } = "CTRL+SHIFT+M";
    public string DiscordDeafenHotkey { get; set; } = "CTRL+SHIFT+D";
    public string DiscordStreamHotkey { get; set; } = "CTRL+SHIFT+S";

    /// <summary>Phones that were paired with a code. Only these can connect.</summary>
    public List<TrustedDevice> TrustedDevices { get; set; } = new();

    public List<DeckButton> GetOrCreateDeckButtons()
    {
        if (DeckButtons == null || DeckButtons.Count == 0)
        {
            DeckButtons = StreamDeckService.CreateDefaults();
        }
        return DeckButtons;
    }

    private static string Folder => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "AudioHub");

    private static string FilePath => Path.Combine(Folder, "settings.json");

    public static AppSettings Load()
    {
        try
        {
            if (File.Exists(FilePath))
                return JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(FilePath)) ?? new AppSettings();

            // Older versions kept only the microphone device in a text file.
            var old = Path.Combine(Folder, "mic_device.txt");
            if (File.Exists(old))
            {
                var id = File.ReadAllText(old).Trim();
                return new AppSettings { MicDeviceId = id.Length > 0 ? id : null };
            }
        }
        catch
        {
            // Unreadable settings: fall back to defaults.
        }
        return new AppSettings();
    }

    public void Save()
    {
        try
        {
            Directory.CreateDirectory(Folder);
            File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
        }
        catch
        {
            // Not critical.
        }
    }
}

/// <summary>Starts Audio Hub when you sign in to Windows (hidden in the tray).</summary>
public static class StartupRegistration
{
    private const string KeyPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string ValueName = "AudioHub";

    public static bool IsEnabled()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(KeyPath);
            return key?.GetValue(ValueName) != null;
        }
        catch
        {
            return false;
        }
    }

    public static void Set(bool enabled)
    {
        using var key = Registry.CurrentUser.OpenSubKey(KeyPath, writable: true)
                        ?? Registry.CurrentUser.CreateSubKey(KeyPath);

        if (enabled)
        {
            var path = Environment.ProcessPath;
            if (path != null) key.SetValue(ValueName, $"\"{path}\" --tray");
        }
        else
        {
            key.DeleteValue(ValueName, throwOnMissingValue: false);
        }
    }
}
