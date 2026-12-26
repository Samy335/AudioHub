using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace AudioHub.Services;

public sealed class UpdateInfo
{
    public required string TagName { get; init; }
    public required Version RemoteVersion { get; init; }
    public required string CurrentVersionText { get; init; }
    public required string ReleaseNotes { get; init; }
    public required string ReleaseUrl { get; init; }
    public required string AssetName { get; init; }
    public required string DownloadUrl { get; init; }
    public long ExpectedSize { get; init; }
    public string? ExpectedSha256 { get; init; }
    public bool IsUpdateAvailable { get; init; }
    public bool IsAlreadyDownloaded { get; init; }
}

/// <summary>
/// Checks GitHub Releases for newer Audio Hub builds, downloads and verifies AudioHub.exe,
/// and swaps the running executable cleanly using a detached helper script.
/// </summary>
public static class UpdateService
{
    public const string RepoOwner = "Samy335";
    public const string RepoName = "AudioHub";
    public const string LatestReleaseApiUrl = $"https://api.github.com/repos/{RepoOwner}/{RepoName}/releases/latest";
    public const string ReleasesPageUrl = $"https://github.com/{RepoOwner}/{RepoName}/releases";

    private static readonly HttpClient Http = new()
    {
        Timeout = TimeSpan.FromMinutes(3)
    };

    static UpdateService()
    {
        Http.DefaultRequestHeaders.UserAgent.ParseAdd($"AudioHub-Windows/{CurrentVersionText}");
        Http.DefaultRequestHeaders.Accept.ParseAdd("application/vnd.github+json");
    }

    public static Version CurrentVersion
    {
        get
        {
            var asm = Assembly.GetEntryAssembly() ?? Assembly.GetExecutingAssembly();
            var infoVer = asm.GetCustomAttribute<AssemblyInformationalVersionAttribute>()?.InformationalVersion;
            if (!string.IsNullOrWhiteSpace(infoVer) && TryParseVersion(infoVer, out var parsedInfo))
                return parsedInfo;
            var v = asm.GetName().Version;
            if (v != null)
                return NormalizeVersion(v);
            return new Version(2, 3, 0);
        }
    }

    public static string CurrentVersionText
    {
        get
        {
            var v = CurrentVersion;
            return $"{v.Major}.{v.Minor}.{Math.Max(0, v.Build)}";
        }
    }

    public static async Task<UpdateInfo?> CheckForUpdateAsync(CancellationToken ct = default)
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, LatestReleaseApiUrl);
        using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        timeoutCts.CancelAfter(TimeSpan.FromSeconds(12));

        using var resp = await Http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, timeoutCts.Token);
        resp.EnsureSuccessStatusCode();

        await using var stream = await resp.Content.ReadAsStreamAsync(timeoutCts.Token);
        using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: timeoutCts.Token);
        var root = doc.RootElement;

        string tagName = root.TryGetProperty("tag_name", out var tagEl) ? tagEl.GetString() ?? "" : "";
        if (!TryParseVersion(tagName, out var remoteVer))
            return null;

        string releaseNotes = root.TryGetProperty("body", out var bodyEl) ? bodyEl.GetString() ?? "" : "";
        string releaseUrl = root.TryGetProperty("html_url", out var urlEl) ? urlEl.GetString() ?? ReleasesPageUrl : ReleasesPageUrl;

        string assetName = "";
        string downloadUrl = "";
        long expectedSize = 0;
        string? expectedSha256 = null;

        if (root.TryGetProperty("assets", out var assetsEl) && assetsEl.ValueKind == JsonValueKind.Array)
        {
            foreach (var asset in assetsEl.EnumerateArray())
            {
                string name = asset.TryGetProperty("name", out var nEl) ? nEl.GetString() ?? "" : "";
                if (!name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                    continue;

                assetName = name;
                downloadUrl = asset.TryGetProperty("browser_download_url", out var dEl) ? dEl.GetString() ?? "" : "";
                expectedSize = asset.TryGetProperty("size", out var sEl) ? sEl.GetInt64() : 0;
                if (asset.TryGetProperty("digest", out var digEl) && digEl.ValueKind == JsonValueKind.String)
                {
                    string dig = digEl.GetString() ?? "";
                    if (dig.StartsWith("sha256:", StringComparison.OrdinalIgnoreCase))
                        expectedSha256 = dig["sha256:".Length..].Trim().ToLowerInvariant();
                }
                if (name.Equals("AudioHub.exe", StringComparison.OrdinalIgnoreCase))
                    break;
            }
        }

        bool isAvailable = remoteVer > CurrentVersion && !string.IsNullOrWhiteSpace(downloadUrl);
        bool isDownloaded = false;
        if (isAvailable)
        {
            string cachedPath = GetCachedExePath(remoteVer);
            isDownloaded = await VerifyExecutableAsync(cachedPath, expectedSize, expectedSha256, timeoutCts.Token);
        }

        return new UpdateInfo
        {
            TagName = tagName,
            RemoteVersion = remoteVer,
            CurrentVersionText = CurrentVersionText,
            ReleaseNotes = releaseNotes.Trim(),
            ReleaseUrl = releaseUrl,
            AssetName = assetName,
            DownloadUrl = downloadUrl,
            ExpectedSize = expectedSize,
            ExpectedSha256 = expectedSha256,
            IsUpdateAvailable = isAvailable,
            IsAlreadyDownloaded = isDownloaded
        };
    }

    private static string GetUpdateDir() => Path.Combine(Path.GetTempPath(), "AudioHub-Updates");

    private static string GetCachedExePath(Version remoteVer)
    {
        string safeVer = $"{remoteVer.Major}.{remoteVer.Minor}.{Math.Max(0, remoteVer.Build)}";
        return Path.Combine(GetUpdateDir(), $"AudioHub-{safeVer}.exe");
    }

    private static async Task<bool> VerifyExecutableAsync(string path, long expectedSize, string? expectedSha256, CancellationToken ct)
    {
        try
        {
            var fi = new FileInfo(path);
            if (!fi.Exists || fi.Length < 1_000_000) return false;
            if (expectedSize > 0 && fi.Length != expectedSize) return false;

            byte[] magic = new byte[2];
            await using (var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read))
            {
                if (await fs.ReadAsync(magic, ct) != 2 || magic[0] != 0x4D || magic[1] != 0x5A)
                    return false;
            }

            if (!string.IsNullOrWhiteSpace(expectedSha256))
            {
                await using var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read);
                byte[] hash = await SHA256.HashDataAsync(fs, ct);
                string actualHex = Convert.ToHexString(hash).ToLowerInvariant();
                if (!actualHex.Equals(expectedSha256, StringComparison.OrdinalIgnoreCase))
                    return false;
            }

            return true;
        }
        catch
        {
            return false;
        }
    }

    public static async Task DownloadAndApplyAsync(
        UpdateInfo info,
        IProgress<(double Percent, string Status)>? progress = null,
        CancellationToken ct = default)
    {
        if (string.IsNullOrWhiteSpace(info.DownloadUrl))
            throw new InvalidOperationException("No AudioHub.exe download asset was found in the latest release.");

        string? currentExe = Environment.ProcessPath;
        if (string.IsNullOrWhiteSpace(currentExe) || !File.Exists(currentExe))
            throw new InvalidOperationException("Could not determine the running AudioHub.exe path.");

        if (Path.GetFileName(currentExe).Equals("dotnet.exe", StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Auto-update is only available when running the published AudioHub.exe binary.");

        string updateDir = GetUpdateDir();
        Directory.CreateDirectory(updateDir);

        string tempExe = GetCachedExePath(info.RemoteVersion);
        string partExe = tempExe + ".part";

        // Reuse already-downloaded & verified update binary on disk instead of re-downloading.
        bool alreadyValid = await VerifyExecutableAsync(tempExe, info.ExpectedSize, info.ExpectedSha256, ct);
        if (alreadyValid)
        {
            progress?.Report((100, $"Using downloaded {info.TagName}…"));
        }
        else
        {
            try { if (File.Exists(partExe)) File.Delete(partExe); } catch { }

            progress?.Report((0, $"Downloading {info.TagName}…"));

            using (var resp = await Http.GetAsync(info.DownloadUrl, HttpCompletionOption.ResponseHeadersRead, ct))
            {
                resp.EnsureSuccessStatusCode();
                long total = resp.Content.Headers.ContentLength ?? info.ExpectedSize;

                await using var netStream = await resp.Content.ReadAsStreamAsync(ct);
                await using var fileStream = new FileStream(partExe, FileMode.Create, FileAccess.Write, FileShare.None, 81920, useAsync: true);

                var buffer = new byte[81920];
                long received = 0;
                int read;
                long lastReportTick = 0;

                while ((read = await netStream.ReadAsync(buffer, ct)) > 0)
                {
                    await fileStream.WriteAsync(buffer.AsMemory(0, read), ct);
                    received += read;

                    long now = Environment.TickCount64;
                    if (now - lastReportTick >= 80 || (total > 0 && received >= total))
                    {
                        lastReportTick = now;
                        double pct = total > 0 ? Math.Min(100, received * 100.0 / total) : 0;
                        string label = total > 0
                            ? $"Downloading {info.TagName}… {received / 1048576.0:F1} / {total / 1048576.0:F1} MB"
                            : $"Downloading {info.TagName}… {received / 1048576.0:F1} MB";
                        progress?.Report((pct, label));
                    }
                }
            }

            progress?.Report((100, "Verifying update…"));

            if (!await VerifyExecutableAsync(partExe, info.ExpectedSize, info.ExpectedSha256, ct))
            {
                TryDelete(partExe);
                throw new InvalidOperationException("Downloaded update failed verification. Please try again.");
            }

            TryDelete(tempExe);
            File.Move(partExe, tempExe);
        }

        string targetDir = Path.GetDirectoryName(currentExe) ?? "";
        bool needsElevation = !CanWriteToDirectory(targetDir);

        string scriptPath = Path.Combine(updateDir, "apply-update.cmd");
        int pid = Environment.ProcessId;
        string backupExe = currentExe + ".bak";

        string script = BuildUpdaterScript(pid, tempExe, currentExe, backupExe);
        await File.WriteAllTextAsync(scriptPath, script, Encoding.ASCII, ct);

        progress?.Report((100, "Restarting to install update…"));

        var psi = new ProcessStartInfo("cmd.exe", $"/c \"\"{scriptPath}\"\"")
        {
            UseShellExecute = needsElevation,
            CreateNoWindow = true,
            WindowStyle = ProcessWindowStyle.Hidden,
            WorkingDirectory = updateDir
        };
        if (needsElevation)
            psi.Verb = "runas";

        Process.Start(psi);
    }

    private static string BuildUpdaterScript(int pid, string newExe, string targetExe, string backupExe)
    {
        // Escape any '%' in paths for cmd batch expansion.
        string n = newExe.Replace("%", "%%");
        string t = targetExe.Replace("%", "%%");
        string b = backupExe.Replace("%", "%%");

        return $"""
            @echo off
            setlocal
            set "PID={pid}"
            set "NEWEXE={n}"
            set "TARGET={t}"
            set "BACKUP={b}"

            for /L %%i in (1,1,40) do (
                tasklist /FI "PID eq %PID%" /NH 2>NUL | find " %PID% " >NUL
                if errorlevel 1 goto ready
                ping -n 2 127.0.0.1 >NUL
            )

            :ready
            if exist "%BACKUP%" del /F /Q "%BACKUP%" >NUL 2>&1

            for /L %%i in (1,1,15) do (
                move /Y "%TARGET%" "%BACKUP%" >NUL 2>&1
                if not errorlevel 1 goto moved_old
                ping -n 2 127.0.0.1 >NUL
            )
            goto fail

            :moved_old
            move /Y "%NEWEXE%" "%TARGET%" >NUL 2>&1
            if errorlevel 1 (
                copy /Y "%NEWEXE%" "%TARGET%" >NUL 2>&1
                if errorlevel 1 (
                    move /Y "%BACKUP%" "%TARGET%" >NUL 2>&1
                    goto fail
                )
                del /F /Q "%NEWEXE%" >NUL 2>&1
            )

            del /F /Q "%BACKUP%" >NUL 2>&1
            start "" "%TARGET%"
            del /F /Q "%~f0" >NUL 2>&1
            exit /b 0

            :fail
            start "" "%TARGET%"
            del /F /Q "%~f0" >NUL 2>&1
            exit /b 1
            """;
    }

    private static bool CanWriteToDirectory(string dir)
    {
        try
        {
            string probe = Path.Combine(dir, $".audiohub-write-test-{Guid.NewGuid():N}");
            using (File.Create(probe, 1, FileOptions.DeleteOnClose)) { }
            return true;
        }
        catch
        {
            return false;
        }
    }

    private static void TryDelete(string path)
    {
        try { if (File.Exists(path)) File.Delete(path); } catch { }
    }

    public static bool TryParseVersion(string raw, out Version version)
    {
        version = new Version(0, 0, 0);
        if (string.IsNullOrWhiteSpace(raw)) return false;

        string clean = raw.Trim();
        if (clean.StartsWith("v", StringComparison.OrdinalIgnoreCase))
            clean = clean[1..];

        int cut = clean.IndexOfAny(['-', '+', ' ']);
        if (cut > 0) clean = clean[..cut];

        if (!Version.TryParse(clean, out var parsed) || parsed == null)
        {
            if (int.TryParse(clean, out int major))
            {
                version = new Version(major, 0, 0);
                return true;
            }
            return false;
        }

        version = NormalizeVersion(parsed);
        return true;
    }

    private static Version NormalizeVersion(Version v) =>
        new(Math.Max(0, v.Major), Math.Max(0, v.Minor), Math.Max(0, v.Build), Math.Max(0, v.Revision));
}
