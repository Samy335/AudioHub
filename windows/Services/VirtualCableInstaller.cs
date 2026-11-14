using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Text.RegularExpressions;

namespace AudioHub.Services;

/// <summary>
/// Downloads the official VB-CABLE driver pack from vb-audio.com and starts its installer.
/// VB-CABLE is donationware by VB-Audio Software (https://vb-cable.com); it is what makes the phone
/// microphone show up as a real microphone in other apps. Installing a driver needs administrator rights,
/// so Windows shows its own prompt.
/// </summary>
public static class VirtualCableInstaller
{
    private const string PageUrl = "https://vb-audio.com/Cable/";
    private const string DownloadBase = "https://download.vb-audio.com/";
    private const string FallbackPath = "Download_CABLE/VBCABLE_Driver_Pack43.zip";

    public static async Task InstallAsync(IProgress<string> progress, CancellationToken ct)
    {
        var workDir = Path.Combine(Path.GetTempPath(), "AudioHub-VBCable");
        if (Directory.Exists(workDir)) Directory.Delete(workDir, recursive: true);
        Directory.CreateDirectory(workDir);

        var zipPath = Path.Combine(workDir, "pack.zip");
        var extractDir = Path.Combine(workDir, "pack");

        using (var http = new HttpClient { Timeout = TimeSpan.FromMinutes(3) })
        {
            http.DefaultRequestHeaders.UserAgent.ParseAdd("AudioHub/1.0");

            progress.Report("Looking for the latest VB-CABLE…");
            var url = await FindDownloadUrlAsync(http, ct);

            progress.Report("Downloading VB-CABLE from vb-audio.com…");
            using var response = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct);
            response.EnsureSuccessStatusCode();
            await using var file = File.Create(zipPath);
            await response.Content.CopyToAsync(file, ct);
        }

        progress.Report("Unpacking…");
        ZipFile.ExtractToDirectory(zipPath, extractDir);

        var setup = FindSetup(extractDir)
                    ?? throw new FileNotFoundException("The downloaded package has no installer.");

        progress.Report("Windows will ask for permission. Allow it, then press \"Install Driver\" in the VB-CABLE window.");
        var info = new ProcessStartInfo(setup)
        {
            UseShellExecute = true,
            Verb = "runas",
            WorkingDirectory = Path.GetDirectoryName(setup)!
        };
        using var process = Process.Start(info);
        if (process != null) await process.WaitForExitAsync(ct);
    }

    private static async Task<string> FindDownloadUrlAsync(HttpClient http, CancellationToken ct)
    {
        try
        {
            var html = await http.GetStringAsync(PageUrl, ct);
            var best = Regex.Matches(html, @"Download_CABLE/VBCABLE_Driver_Pack(\d+)\.zip", RegexOptions.IgnoreCase)
                .Select(m => (Path: m.Value, Version: int.Parse(m.Groups[1].Value)))
                .OrderByDescending(x => x.Version)
                .FirstOrDefault();
            if (best.Path != null) return DownloadBase + best.Path;
        }
        catch (HttpRequestException)
        {
            // Fall back to a known package below.
        }
        return DownloadBase + FallbackPath;
    }

    private static string? FindSetup(string folder)
    {
        var wanted = Environment.Is64BitOperatingSystem ? "VBCABLE_Setup_x64.exe" : "VBCABLE_Setup.exe";
        return Directory.GetFiles(folder, wanted, SearchOption.AllDirectories).FirstOrDefault();
    }
}
