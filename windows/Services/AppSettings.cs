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

    /// <summary>Phones that were paired with a code. Only these can connect.</summary>
    public List<TrustedDevice> TrustedDevices { get; set; } = new();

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
