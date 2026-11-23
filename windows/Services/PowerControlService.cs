using System.Diagnostics;
using System.Runtime.InteropServices;

namespace AudioHub.Services;

/// <summary>
/// Executes Windows power actions requested by a paired phone: Lock (login screen), Sleep, or Shutdown.
/// </summary>
public static class PowerControlService
{
    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool LockWorkStation();

    [DllImport("powrprof.dll", SetLastError = true)]
    private static extern bool SetSuspendState(bool hibernate, bool forceCritical, bool disableWakeEvent);

    public static void Execute(string action)
    {
        switch (action)
        {
            case "lock":
                LockWorkStation();
                break;

            case "sleep":
                // Suspend (not hibernate), non-critical, allow wake events.
                SetSuspendState(false, false, false);
                break;

            case "restart":
                Process.Start(new ProcessStartInfo("shutdown.exe", "/r /t 3 /c \"Restart requested from Audio Hub phone app\"")
                {
                    CreateNoWindow = true,
                    UseShellExecute = false
                });
                break;

            case "shutdown":
                Process.Start(new ProcessStartInfo("shutdown.exe", "/s /t 3 /c \"Shutdown requested from Audio Hub phone app\"")
                {
                    CreateNoWindow = true,
                    UseShellExecute = false
                });
                break;
        }
    }
}
