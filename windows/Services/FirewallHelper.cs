using System.Diagnostics;

namespace AudioHub.Services;

/// <summary>
/// Checks and adds/removes Windows Firewall inbound rules for Audio Hub (TCP 5530/5532, UDP 5531).
/// Adding or removing rules triggers a standard Windows UAC administrator prompt.
/// </summary>
public static class FirewallHelper
{
    private const string TcpRuleName = "Audio Hub (TCP 5530, 5532)";
    private const string UdpRuleName = "Audio Hub (UDP 5531)";

    public static bool AreRulesInstalled()
    {
        try
        {
            var psi = new ProcessStartInfo("netsh", $"advfirewall firewall show rule name=\"{TcpRuleName}\"")
            {
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
                CreateNoWindow = true
            };
            using var p = Process.Start(psi);
            if (p == null) return false;
            string output = p.StandardOutput.ReadToEnd();
            p.WaitForExit(3000);
            return p.ExitCode == 0 && output.Contains(TcpRuleName, StringComparison.OrdinalIgnoreCase);
        }
        catch
        {
            return false;
        }
    }

    public static async Task AddRulesAsync()
    {
        string exe = Environment.ProcessPath ?? "";
        string progArg = string.IsNullOrEmpty(exe) ? "" : $" program=\"{exe}\"";

        string script =
            $"netsh advfirewall firewall delete rule name=\"{TcpRuleName}\" >nul 2>&1 & " +
            $"netsh advfirewall firewall delete rule name=\"{UdpRuleName}\" >nul 2>&1 & " +
            $"netsh advfirewall firewall add rule name=\"{TcpRuleName}\" dir=in action=allow protocol=TCP localport=5530,5532{progArg} profile=private,public & " +
            $"netsh advfirewall firewall add rule name=\"{UdpRuleName}\" dir=in action=allow protocol=UDP localport=5531{progArg} profile=private,public";

        await RunElevatedCmdAsync(script);
    }

    public static async Task RemoveRulesAsync()
    {
        string script =
            $"netsh advfirewall firewall delete rule name=\"{TcpRuleName}\" & " +
            $"netsh advfirewall firewall delete rule name=\"{UdpRuleName}\"";

        await RunElevatedCmdAsync(script);
    }

    private static async Task RunElevatedCmdAsync(string cmdLine)
    {
        var psi = new ProcessStartInfo("cmd.exe", $"/c {cmdLine}")
        {
            UseShellExecute = true,
            Verb = "runas",
            WindowStyle = ProcessWindowStyle.Hidden
        };
        using var p = Process.Start(psi);
        if (p != null) await p.WaitForExitAsync();
    }
}
