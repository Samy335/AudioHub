using System.IO;
using System.Threading;
using System.Windows;

namespace AudioHub;

public partial class App : Application
{
    private Mutex? _instance;
    private EventWaitHandle? _showSignal;

    public App()
    {
        // If anything goes wrong at startup, show the error instead of silently exiting.
        DispatcherUnhandledException += (_, e) =>
        {
            e.Handled = true;
            Report(e.Exception);
            Shutdown(1);
        };

        AppDomain.CurrentDomain.UnhandledException += (_, e) =>
            Report(e.ExceptionObject as Exception);
    }

    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);

        // Only one Audio Hub at a time: a second launch just brings the first one to the front.
        _instance = new Mutex(true, @"Local\AudioHub-single-instance", out bool first);
        _showSignal = new EventWaitHandle(false, EventResetMode.AutoReset, @"Local\AudioHub-show");
        if (!first)
        {
            _showSignal.Set();
            Shutdown();
            return;
        }

        var waiter = new Thread(() =>
        {
            while (_showSignal!.WaitOne())
                Dispatcher.BeginInvoke(() => (Current.MainWindow as AudioHub.MainWindow)?.ShowFromOutside());
        }) { IsBackground = true };
        waiter.Start();

        // "--tray" is used when Windows starts the app at sign-in: stay hidden next to the clock.
        bool startHidden = e.Args.Contains("--tray", StringComparer.OrdinalIgnoreCase);

        var window = new MainWindow();
        MainWindow = window;
        if (!startHidden) window.Show();
    }

    private static void Report(Exception? ex)
    {
        var text = ex?.ToString() ?? "Unknown error";
        var logPath = Path.Combine(Path.GetTempPath(), "AudioHub-crash.log");
        try { File.WriteAllText(logPath, text); } catch { /* ignore */ }

        MessageBox.Show(
            text + Environment.NewLine + Environment.NewLine + "Saved to: " + logPath,
            "Audio Hub - error",
            MessageBoxButton.OK,
            MessageBoxImage.Error);
    }
}
