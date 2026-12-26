using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Shapes;
using System.Windows.Threading;
using AudioHub.Services;

namespace AudioHub;

public partial class MainWindow : Window
{
    private readonly BluetoothReceiver _bt = new();
    private readonly AppSettings _settings = AppSettings.Load();
    private readonly DeviceAuth _auth;
    private readonly DiscordRpcService _discord;
    private readonly WifiAudioReceiver _wifi;
    private readonly ObservableCollection<BluetoothDeviceItem> _devices = new();
    private readonly ObservableCollection<OutputDeviceInfo> _outputs = new();
    private readonly DispatcherTimer _codeTimer = new() { Interval = TimeSpan.FromSeconds(1) };
    private readonly DispatcherTimer _cursorTimer = new() { Interval = TimeSpan.FromMilliseconds(550) };
    private bool _loadingOutputs;
    private bool _exiting;
    private bool _cleanedUp;
    private UpdateInfo? _availableUpdate;
    private bool _updateBusy;

    // Staged Design Studio preview selections (applied only when user clicks Apply Design)
    private string _previewDesignId = "liquid-studio";
    private string _previewThemeId = "glacier";
    private string _previewGlassMode = "accent";
    private bool _previewOledBlack;

    public MainWindow()
    {
        _auth = new DeviceAuth(_settings);
        _discord = new DiscordRpcService(_settings);
        _wifi = new WifiAudioReceiver(_auth, _settings, _discord);

        InitializeComponent();

        // Never taller than the screen (the title bar and taskbar need room too).
        Height = Math.Min(Height, SystemParameters.WorkArea.Height - 40);
        Width = Math.Min(Width, SystemParameters.WorkArea.Width - 40);
        WindowStartupLocation = WindowStartupLocation.CenterScreen;

        SetupTray();

        DeviceList.ItemsSource = _devices;
        MicDeviceList.ItemsSource = _outputs;
        AddressText.Text = FormatAddresses();
        VolumeSlider.Value = Math.Clamp(_settings.AudioVolume, 0f, 1f);
        _wifi.Volume = (float)VolumeSlider.Value;
        VolumePercentText.Text = $"{(int)Math.Round(VolumeSlider.Value * 100)}%";
        _wifi.LatencyMode = _settings.LatencyMode;
        LatencyLowRadio.IsChecked = _settings.LatencyMode == "Low";
        LatencyStableRadio.IsChecked = _settings.LatencyMode == "Stable";
        LatencyBalancedRadio.IsChecked = _settings.LatencyMode != "Low" && _settings.LatencyMode != "Stable";

        CloseToTrayCheck.IsChecked = _settings.CloseToTray;
        AutoStartCheck.IsChecked = _settings.AutoStartReceiving;
        StartWithWindowsCheck.IsChecked = StartupRegistration.IsEnabled();
        AllowRemotePowerCheck.IsChecked = _settings.AllowRemotePower;
        _wifi.AllowRemotePower = _settings.AllowRemotePower;
        _previewDesignId = _settings.DesignId;
        _previewThemeId = _settings.ThemeId;
        _previewGlassMode = _settings.GlassMode;
        _previewOledBlack = _settings.OledBlack;
        OledBlackCheck.IsChecked = _settings.OledBlack;
        ScanlinesCheck.IsChecked = _settings.ShowScanlines;
        SourceInitialized += (_, _) => ApplyTheme();
        BuildDesignStudio();
        ApplyTheme();
        DiscordClientIdBox.Text = _settings.DiscordClientId;
        DiscordClientSecretBox.Text = _settings.DiscordClientSecret;
        DiscordMuteKeyBox.Text = _settings.DiscordMuteHotkey;
        DiscordDeafenKeyBox.Text = _settings.DiscordDeafenHotkey;
        DiscordStreamKeyBox.Text = _settings.DiscordStreamHotkey;

        _discord.StateChanged += () => Dispatcher.BeginInvoke(() =>
        {
            DiscordMuteKeyBox.Text = _settings.DiscordMuteHotkey;
            DiscordDeafenKeyBox.Text = _settings.DiscordDeafenHotkey;
            DiscordStreamKeyBox.Text = _settings.DiscordStreamHotkey;
        });

        SidebarVersionLabel.Text = $"PC Link · v{UpdateService.CurrentVersionText}";
        TopVersionLabel.Text = $"v{UpdateService.CurrentVersionText}";
        UpdateVersionText.Text = $"Installed: v{UpdateService.CurrentVersionText}";
        _discord.StateChanged += () => Dispatcher.BeginInvoke(() =>
        {
            var snap = _discord.GetSnapshot();
            DiscordRpcStatusText.Text = snap.Status;
            DiscordRpcStatusText.Foreground = snap.RpcConnected ? GreenBrush : (Brush)Application.Current.FindResource("AmberBrush");
        });
        _discord.StartIfConfigured();
        _ = RefreshFirewallStatusAsync();

        _wifi.StatusChanged += text => Dispatcher.BeginInvoke(() => WifiStatus.Text = text);
        _wifi.LevelChanged += level => Dispatcher.BeginInvoke(() => LevelBar.SetLevel(level));
        _wifi.MicStatusChanged += text => Dispatcher.BeginInvoke(() => MicStatus.Text = text);
        _wifi.MicLevelChanged += level => Dispatcher.BeginInvoke(() => MicLevelBar.SetLevel(level));
        _wifi.ListeningChanged += on => Dispatcher.BeginInvoke(() =>
        {
            WifiBtn.Content = on ? "Stop Receiving" : "Start Receiving";
            SetLight(LightListen, on, GreenBrush);
            DetailListen.Text = on ? "Listening" : "Stopped";
            SidebarStatusLabel.Text = on ? "Wi-Fi Live · Low CPU" : "Receiver Stopped";
            if (!on)
            {
                WifiStatus.Text = "Stopped";
                MicStatus.Text = "Start receiving to use the phone microphone";
                LevelBar.Reset();
                MicLevelBar.Reset();
            }
        });
        _wifi.ConnectionChanged += (kind, text) => Dispatcher.BeginInvoke(() =>
        {
            var (light, detail, brush) = kind switch
            {
                "audio" => (LightAudio, DetailAudio, GreenBrush),
                "mic" => (LightMic, DetailMic, GreenBrush),
                "pc-audio" => (LightPcAudio, DetailPcAudio, GreenBrush),
                _ => (LightMixer, DetailMixer, GreenBrush)
            };
            SetLight(light, text != null, brush);
            detail.Text = text ?? "NOT CONNECTED";
        });

        _auth.Changed += () => Dispatcher.BeginInvoke(() => UpdatePairing(refreshDevices: true));
        _auth.Paired += name => Dispatcher.BeginInvoke(() => PairMessage.Text = $"PAIRED: {name}");
        _auth.Refused += remote => Dispatcher.BeginInvoke(() => PairMessage.Text = $"REFUSED A DEVICE AT {remote}");
        _codeTimer.Tick += (_, _) => UpdatePairing(refreshDevices: false);
        _cursorTimer.Tick += (_, _) =>
        {
            double op = BlinkCursor.Opacity > 0.5 ? 0 : 1;
            BlinkCursor.Opacity = op;
            TopBlinkCursor.Opacity = op;
        };
        IsVisibleChanged += (_, _) => SyncUiTimers();

        DetailListen.Text = "STOPPED";
        DetailAudio.Text = DetailMic.Text = DetailPcAudio.Text = DetailMixer.Text = "NOT CONNECTED";
        BtStatusLine.Text = "NOT CONNECTED";
        UpdateBtButton();

        // First run: show a code straight away so the first phone can pair.
        if (_auth.Devices.Count == 0) _auth.GenerateCode();
        UpdatePairing(refreshDevices: true);

        _bt.ConnectionChanged += (id, connected) => Dispatcher.BeginInvoke(() =>
        {
            var item = _devices.FirstOrDefault(d => d.Id == id);
            if (item != null) item.Status = connected ? "Connected" : "Paired";
            UpdateBtButton();
        });

        // Don't block Windows shutdown or sign-out just because "close to tray" is on.
        Application.Current.SessionEnding += (_, _) => _exiting = true;

        // Done here, not in Loaded, so a window that starts hidden in the tray still works.
        RefreshOutputs();
        if (_settings.AutoStartReceiving) StartWifi();

        Loaded += async (_, _) =>
        {
            await RefreshDevicesAsync();
            _ = CheckForUpdatesAsync(silent: true);
        };
        Closed += (_, _) => Cleanup();
    }

    // ---- System tray ----
    private System.Windows.Forms.NotifyIcon? _tray;
    private bool _trayTipShown;

    private void SetupTray()
    {
        System.Drawing.Icon icon;
        try
        {
            icon = (Environment.ProcessPath is { } path ? System.Drawing.Icon.ExtractAssociatedIcon(path) : null)
                   ?? System.Drawing.SystemIcons.Application;
        }
        catch
        {
            icon = System.Drawing.SystemIcons.Application;
        }

        var menu = new System.Windows.Forms.ContextMenuStrip();
        menu.Items.Add("Open Audio Hub", null, (_, _) => RestoreFromTray());
        menu.Items.Add("Exit", null, (_, _) => ExitApp());

        _tray = new System.Windows.Forms.NotifyIcon
        {
            Icon = icon,
            Text = "Audio Hub",
            ContextMenuStrip = menu,
            Visible = true
        };
        _tray.DoubleClick += (_, _) => RestoreFromTray();
    }

    protected override void OnStateChanged(EventArgs e)
    {
        base.OnStateChanged(e);
        if (WindowState == WindowState.Minimized) HideToTray();
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        if (!_exiting && _settings.CloseToTray)
        {
            e.Cancel = true;
            HideToTray();
            return;
        }
        base.OnClosing(e);
    }

    private void HideToTray()
    {
        Hide(); // only the tray icon is left; everything keeps running
        if (!_trayTipShown && _tray != null)
        {
            _trayTipShown = true;
            _tray.ShowBalloonTip(2500, "Audio Hub", "Still running here. Double-click the icon to open it.",
                System.Windows.Forms.ToolTipIcon.Info);
        }
    }

    /// <summary>Called when the user starts Audio Hub a second time: show this window instead.</summary>
    internal void ShowFromOutside() => RestoreFromTray();

    private void RestoreFromTray()
    {
        Show();
        WindowState = WindowState.Normal;
        Activate();
    }

    private void ExitApp()
    {
        _exiting = true;
        Cleanup();
        Application.Current.Shutdown();
    }

    private void Cleanup()
    {
        if (_cleanedUp) return;
        _cleanedUp = true;

        _codeTimer.Stop();
        _cursorTimer.Stop();

        _tray?.Dispose(); // removes the icon from the tray so no ghost icon is left behind
        _tray = null;
        _wifi.Dispose();
        _discord.Dispose();
        _bt.Dispose();
    }

    // ---- Dark title bar on Windows 10 20H1+ / Windows 11 ----
    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int value, int size);

    protected override void OnSourceInitialized(EventArgs e)
    {
        base.OnSourceInitialized(e);
        var hwnd = new WindowInteropHelper(this).Handle;
        int on = 1;
        DwmSetWindowAttribute(hwnd, 20 /* DWMWA_USE_IMMERSIVE_DARK_MODE */, ref on, sizeof(int));
    }

    // ---- Tabs and settings ----
    private void Tab_Click(object sender, RoutedEventArgs e)
    {
        int idx = TabWifi.IsChecked == true ? 1 : TabSettings.IsChecked == true ? 2 : 0;
        SyncNavigation(idx);
    }

    private void SideTab_Click(object sender, RoutedEventArgs e)
    {
        int idx = SideTabWifi.IsChecked == true ? 1 : SideTabSettings.IsChecked == true ? 2 : 0;
        SyncNavigation(idx);
    }

    private void SyncNavigation(int idx)
    {
        TabBluetooth.IsChecked = idx == 0;
        TabWifi.IsChecked = idx == 1;
        TabSettings.IsChecked = idx == 2;
        SideTabBluetooth.IsChecked = idx == 0;
        SideTabWifi.IsChecked = idx == 1;
        SideTabSettings.IsChecked = idx == 2;

        PageBluetooth.Visibility = idx == 0 ? Visibility.Visible : Visibility.Collapsed;
        PageWifi.Visibility = idx == 1 ? Visibility.Visible : Visibility.Collapsed;
        PageSettings.Visibility = idx == 2 ? Visibility.Visible : Visibility.Collapsed;
        if (idx == 0 && _devices.Count == 0) _ = RefreshDevicesAsync();
    }

    private static readonly Brush GreenBrush = (Brush)Application.Current.FindResource("GreenBrush");
    private static readonly Brush LedOffBrush = (Brush)Application.Current.FindResource("LedOffBrush");

    private static void SetLight(Ellipse light, bool on, Brush onBrush)
    {
        light.Fill = on ? onBrush : LedOffBrush;
        light.Effect = on
            ? new System.Windows.Media.Effects.DropShadowEffect
            {
                Color = ((SolidColorBrush)onBrush).Color, BlurRadius = 12, ShadowDepth = 0, Opacity = 0.9
            }
            : null;
    }

    private void BuildDesignStudio()
    {
        var stagedDesign = ThemeService.GetDesign(_previewDesignId);
        var stagedTheme = ThemeService.GetTheme(_previewThemeId);

        // 1. 8 Modern Design Cards
        DesignPresetsPanel.Children.Clear();
        foreach (var d in ThemeService.Designs)
        {
            bool selected = d.Id == _previewDesignId;
            bool isApplied = d.Id == _settings.DesignId;
            var defTheme = ThemeService.GetTheme(d.DefaultPaletteId);
            var acc = new SolidColorBrush(ThemeService.ParseColor(defTheme.Accent));
            var bg = new SolidColorBrush(ThemeService.ParseColor(defTheme.Panel));
            var txt = new SolidColorBrush(ThemeService.ParseColor(defTheme.Text));

            var stack = new StackPanel();
            stack.Children.Add(new TextBlock
            {
                Text = isApplied ? $"{d.Name} ✓" : d.Name,
                Foreground = selected ? acc : txt,
                FontWeight = FontWeights.SemiBold,
                FontSize = 12
            });
            stack.Children.Add(new TextBlock
            {
                Text = d.LayoutTag,
                Foreground = new SolidColorBrush(ThemeService.ParseColor(defTheme.Muted)),
                FontSize = 10,
                Margin = new Thickness(0, 2, 0, 0)
            });

            var btn = new Button
            {
                Content = stack,
                Background = bg,
                BorderBrush = selected ? acc : new SolidColorBrush(Color.FromArgb(60, 255, 255, 255)),
                BorderThickness = new Thickness(selected ? 2 : 1),
                Padding = new Thickness(11, 7, 11, 7),
                Margin = new Thickness(0, 0, 8, 8),
                Cursor = System.Windows.Input.Cursors.Hand,
                Template = CreateRoundedChipTemplate(10)
            };
            btn.Click += (_, _) =>
            {
                _previewDesignId = d.Id;
                _previewThemeId = d.DefaultPaletteId;
                _previewGlassMode = d.DefaultGlass;
                BuildDesignStudio();
            };
            DesignPresetsPanel.Children.Add(btn);
        }

        // 2. Curated signature colors for the staged design
        SignatureColorsLabel.Text = $"2. Curated Colors for {stagedDesign.Name}";
        DesignColorsPanel.Children.Clear();
        foreach (var pid in stagedDesign.SignaturePalettes)
        {
            DesignColorsPanel.Children.Add(MakePaletteSwatchButton(ThemeService.GetTheme(pid), prominent: true));
        }

        // 3. Full 14-palette modern library (Dark + Light)
        ThemeSwatchesPanel.Children.Clear();
        foreach (var t in ThemeService.Themes)
        {
            ThemeSwatchesPanel.Children.Add(MakePaletteSwatchButton(t, prominent: false));
        }

        // 4. Liquid Glass radio buttons & live preview update
        GlassAccentRadio.IsChecked = _previewGlassMode == "accent";
        GlassFullRadio.IsChecked = _previewGlassMode == "full";
        GlassMatteRadio.IsChecked = _previewGlassMode == "matte";
        OledBlackCheck.IsChecked = _previewOledBlack;

        string glassLabel = _previewGlassMode == "full" ? "Full Liquid Glass"
            : _previewGlassMode == "matte" ? "Solid Matte" : "Liquid Glass (Here & There)";
        bool hasPending = _previewDesignId != _settings.DesignId
            || _previewThemeId != _settings.ThemeId
            || _previewGlassMode != _settings.GlassMode
            || _previewOledBlack != _settings.OledBlack;

        PreviewStatusText.Text = hasPending
            ? $"Previewing: {stagedDesign.Name} · {stagedTheme.Name} · {glassLabel} (click Apply Design)"
            : $"Active: {stagedDesign.Name} · {stagedTheme.Name} · {glassLabel}";
        ApplyDesignBtn.IsEnabled = hasPending;
        ResetPreviewBtn.IsEnabled = hasPending;

        DesignPreview.UpdatePreview(_previewDesignId, _previewThemeId, _previewGlassMode, _previewOledBlack);
    }

    private Button MakePaletteSwatchButton(WindowsTheme t, bool prominent)
    {
        bool selected = t.Id == _previewThemeId;
        var accent = new SolidColorBrush(ThemeService.ParseColor(t.Accent));
        var sec = new SolidColorBrush(ThemeService.ParseColor(t.Secondary));
        var panel = new SolidColorBrush(ThemeService.ParseColor(t.Panel));
        var txt = new SolidColorBrush(ThemeService.ParseColor(t.Text));

        var row = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
        row.Children.Add(new Ellipse { Width = 10, Height = 10, Fill = accent, Margin = new Thickness(0, 0, 4, 0) });
        row.Children.Add(new Ellipse { Width = 7, Height = 7, Fill = sec, Margin = new Thickness(0, 0, 7, 0) });
        row.Children.Add(new TextBlock
        {
            Text = t.Name,
            Foreground = selected ? accent : txt,
            FontSize = prominent ? 11.5 : 10.5,
            FontWeight = selected ? FontWeights.Bold : FontWeights.SemiBold
        });

        var btn = new Button
        {
            Content = row,
            Background = panel,
            BorderBrush = selected ? accent : new SolidColorBrush(t.IsLight ? Color.FromArgb(45, 15, 23, 42) : Color.FromArgb(55, 255, 255, 255)),
            BorderThickness = new Thickness(selected ? 2 : 1),
            Padding = new Thickness(prominent ? 11 : 9, prominent ? 7 : 5, prominent ? 11 : 9, prominent ? 7 : 5),
            Margin = new Thickness(0, 0, 6, 6),
            Cursor = System.Windows.Input.Cursors.Hand,
            Template = CreateRoundedChipTemplate(9)
        };
        btn.Click += (_, _) =>
        {
            _previewThemeId = t.Id;
            BuildDesignStudio();
        };
        return btn;
    }

    private static ControlTemplate CreateRoundedChipTemplate(double radius)
    {
        var tmpl = new ControlTemplate(typeof(Button));
        var border = new FrameworkElementFactory(typeof(Border));
        border.SetValue(Border.CornerRadiusProperty, new CornerRadius(radius));
        border.SetBinding(Border.BackgroundProperty, new System.Windows.Data.Binding("Background") { RelativeSource = System.Windows.Data.RelativeSource.TemplatedParent });
        border.SetBinding(Border.BorderBrushProperty, new System.Windows.Data.Binding("BorderBrush") { RelativeSource = System.Windows.Data.RelativeSource.TemplatedParent });
        border.SetBinding(Border.BorderThicknessProperty, new System.Windows.Data.Binding("BorderThickness") { RelativeSource = System.Windows.Data.RelativeSource.TemplatedParent });
        border.SetBinding(Border.PaddingProperty, new System.Windows.Data.Binding("Padding") { RelativeSource = System.Windows.Data.RelativeSource.TemplatedParent });
        var cp = new FrameworkElementFactory(typeof(ContentPresenter));
        cp.SetValue(ContentPresenter.HorizontalAlignmentProperty, HorizontalAlignment.Center);
        cp.SetValue(ContentPresenter.VerticalAlignmentProperty, VerticalAlignment.Center);
        border.AppendChild(cp);
        tmpl.VisualTree = border;
        return tmpl;
    }

    private void GlassMode_Click(object sender, RoutedEventArgs e)
    {
        _previewGlassMode = GlassFullRadio.IsChecked == true ? "full"
            : GlassMatteRadio.IsChecked == true ? "matte"
            : "accent";
        BuildDesignStudio();
    }

    private void Appearance_Click(object sender, RoutedEventArgs e)
    {
        _previewOledBlack = OledBlackCheck.IsChecked == true;
        _settings.ShowScanlines = ScanlinesCheck.IsChecked == true;
        _settings.Save();
        ScanlinesOverlay.Visibility = _settings.ShowScanlines ? Visibility.Visible : Visibility.Collapsed;
        BuildDesignStudio();
    }

    private void ApplyDesign_Click(object sender, RoutedEventArgs e)
    {
        _settings.DesignId = _previewDesignId;
        _settings.ThemeId = _previewThemeId;
        _settings.GlassMode = _previewGlassMode;
        _settings.OledBlack = _previewOledBlack;
        _settings.Save();
        ApplyTheme();
        BuildDesignStudio();
    }

    private void ResetDesignPreview_Click(object sender, RoutedEventArgs e)
    {
        _previewDesignId = _settings.DesignId;
        _previewThemeId = _settings.ThemeId;
        _previewGlassMode = _settings.GlassMode;
        _previewOledBlack = _settings.OledBlack;
        BuildDesignStudio();
    }

    private void ApplyTheme()
    {
        var d = ThemeService.GetDesign(_settings.DesignId);
        ThemeService.Apply(_settings.DesignId, _settings.ThemeId, _settings.GlassMode, _settings.OledBlack, this);

        // 1. Dynamically switch navigation chrome placement across 8 architectures
        LeftRailCol.Width = new GridLength(0);
        RightRailCol.Width = new GridLength(0);
        SidebarPanel.Visibility = Visibility.Collapsed;
        TopBarPanel.Visibility = Visibility.Collapsed;
        BlinkCursor.Visibility = d.UseMonoFont ? Visibility.Visible : Visibility.Collapsed;
        TopBlinkCursor.Visibility = d.UseMonoFont ? Visibility.Visible : Visibility.Collapsed;

        switch (d.NavMode)
        {
            case "right-rail":
                RightRailCol.Width = new GridLength(204);
                Grid.SetColumn(SidebarPanel, 2);
                Grid.SetRow(SidebarPanel, 0);
                Grid.SetRowSpan(SidebarPanel, 3);
                SidebarPanel.Margin = new Thickness(0, 14, 14, 14);
                SidebarPanel.CornerRadius = new CornerRadius(d.CardRadius);
                SidebarPanel.Visibility = Visibility.Visible;
                break;

            case "top-pill":
            case "top-bleed":
                Grid.SetColumn(TopBarPanel, 0);
                Grid.SetColumnSpan(TopBarPanel, 3);
                Grid.SetRow(TopBarPanel, 0);
                TopBarPanel.Margin = d.NavMode == "top-bleed"
                    ? new Thickness(0, 0, 0, 6)
                    : new Thickness(18, 14, 18, 6);
                TopBarPanel.CornerRadius = d.NavMode == "top-bleed"
                    ? new CornerRadius(0, 0, d.CardRadius, d.CardRadius)
                    : new CornerRadius(Math.Max(d.CardRadius, 14));
                TopBarPanel.Visibility = Visibility.Visible;
                break;

            case "bottom-dock":
            case "bottom-cyber":
                Grid.SetColumn(TopBarPanel, 0);
                Grid.SetColumnSpan(TopBarPanel, 3);
                Grid.SetRow(TopBarPanel, 2);
                TopBarPanel.Margin = d.NavMode == "bottom-cyber"
                    ? new Thickness(12, 4, 12, 10)
                    : new Thickness(18, 4, 18, 14);
                TopBarPanel.CornerRadius = new CornerRadius(d.CardRadius);
                TopBarPanel.Visibility = Visibility.Visible;
                break;

            default: // "left-rail", "wide-split", "editorial"
                double railW = d.NavMode == "wide-split" ? 236 : d.NavMode == "editorial" ? 176 : 196;
                LeftRailCol.Width = new GridLength(railW);
                Grid.SetColumn(SidebarPanel, 0);
                Grid.SetRow(SidebarPanel, 0);
                Grid.SetRowSpan(SidebarPanel, 3);
                SidebarPanel.Margin = d.NavMode == "wide-split"
                    ? new Thickness(0)
                    : new Thickness(14, 14, 0, 14);
                SidebarPanel.CornerRadius = d.NavMode == "wide-split"
                    ? new CornerRadius(0)
                    : new CornerRadius(d.CardRadius);
                SidebarPanel.Visibility = Visibility.Visible;
                break;
        }
        SidebarDesignLabel.Text = d.Name;

        // 2. Dynamically rearrange workspace cards (Stack vs 2-Col Bento vs 3-Col DAW Rack vs 60/40 Split vs Hi-Fi Deck)
        ApplyWorkspaceLayout(d);

        ScanlinesOverlay.Visibility = (_settings.ShowScanlines || d.UseMonoFont) ? Visibility.Visible : Visibility.Collapsed;
        LevelBar.InvalidateVisual();
        MicLevelBar.InvalidateVisual();
    }

    private void ApplyWorkspaceLayout(WindowsDesignPreset d)
    {
        static void Place(FrameworkElement el, int col, int row, int colSpan = 1, int rowSpan = 1, Thickness? margin = null)
        {
            Grid.SetColumn(el, col);
            Grid.SetRow(el, row);
            Grid.SetColumnSpan(el, colSpan);
            Grid.SetRowSpan(el, rowSpan);
            el.Margin = margin ?? new Thickness(0, 0, 0, 14);
        }

        switch (d.GridMode)
        {
            case "bento-2col":
            case "glass-2col":
            case "cyber-2col":
            case "matte-2col":
                WifiCol0.Width = new GridLength(1, GridUnitType.Star);
                WifiCol1.Width = new GridLength(1, GridUnitType.Star);
                WifiCol2.Width = new GridLength(0);
                Place(WifiLinkCard, 0, 0, margin: new Thickness(0, 0, 8, 12));
                Place(WifiPairCard, 1, 0, margin: new Thickness(8, 0, 0, 12));
                Place(WifiMicCard, 0, 1, colSpan: 2, margin: new Thickness(0, 0, 0, 12));

                BtCol0.Width = new GridLength(1.2, GridUnitType.Star);
                BtCol1.Width = new GridLength(0.8, GridUnitType.Star);
                Place(BtMainCard, 0, 0, margin: new Thickness(0, 0, 8, 12));
                Place(BtHelperCard, 1, 0, margin: new Thickness(8, 0, 0, 12));

                SettingsCol0.Width = new GridLength(1.15, GridUnitType.Star);
                SettingsCol1.Width = new GridLength(0.85, GridUnitType.Star);
                Place(DesignStudioCard, 0, 0, margin: new Thickness(0, 0, 8, 12));
                Place(SystemSettingsCard, 1, 0, margin: new Thickness(8, 0, 0, 12));
                break;

            case "rack-3col":
                // 3-Column DAW Hardware Console Strip Layout!
                WifiCol0.Width = new GridLength(1.05, GridUnitType.Star);
                WifiCol1.Width = new GridLength(0.95, GridUnitType.Star);
                WifiCol2.Width = new GridLength(1.0, GridUnitType.Star);
                Place(WifiLinkCard, 0, 0, margin: new Thickness(0, 0, 6, 10));
                Place(WifiPairCard, 1, 0, margin: new Thickness(6, 0, 6, 10));
                Place(WifiMicCard, 2, 0, margin: new Thickness(6, 0, 0, 10));

                BtCol0.Width = new GridLength(1.25, GridUnitType.Star);
                BtCol1.Width = new GridLength(0.75, GridUnitType.Star);
                Place(BtMainCard, 0, 0, margin: new Thickness(0, 0, 8, 10));
                Place(BtHelperCard, 1, 0, margin: new Thickness(8, 0, 0, 10));

                SettingsCol0.Width = new GridLength(1.1, GridUnitType.Star);
                SettingsCol1.Width = new GridLength(0.9, GridUnitType.Star);
                Place(DesignStudioCard, 0, 0, margin: new Thickness(0, 0, 8, 10));
                Place(SystemSettingsCard, 1, 0, margin: new Thickness(8, 0, 0, 10));
                break;

            case "split-pane":
                // Asymmetric 58 / 42 Dual-Pane Split: Primary card spans Left height, Pairing + Mic stacked on Right!
                WifiCol0.Width = new GridLength(1.35, GridUnitType.Star);
                WifiCol1.Width = new GridLength(1.0, GridUnitType.Star);
                WifiCol2.Width = new GridLength(0);
                Place(WifiLinkCard, 0, 0, rowSpan: 2, margin: new Thickness(0, 0, 10, 14));
                Place(WifiPairCard, 1, 0, margin: new Thickness(10, 0, 0, 14));
                Place(WifiMicCard, 1, 1, margin: new Thickness(10, 0, 0, 14));

                BtCol0.Width = new GridLength(1.3, GridUnitType.Star);
                BtCol1.Width = new GridLength(0.9, GridUnitType.Star);
                Place(BtMainCard, 0, 0, margin: new Thickness(0, 0, 10, 14));
                Place(BtHelperCard, 1, 0, margin: new Thickness(10, 0, 0, 14));

                SettingsCol0.Width = new GridLength(1, GridUnitType.Star);
                SettingsCol1.Width = new GridLength(0);
                Place(DesignStudioCard, 0, 0, margin: new Thickness(0, 0, 0, 16));
                Place(SystemSettingsCard, 0, 1, margin: new Thickness(0, 0, 0, 16));
                break;

            case "hifi-deck":
                // Hi-Fi Mastering Desk: Wide Hero Link on top, Pair + Mic paired below!
                WifiCol0.Width = new GridLength(1, GridUnitType.Star);
                WifiCol1.Width = new GridLength(1, GridUnitType.Star);
                WifiCol2.Width = new GridLength(0);
                Place(WifiLinkCard, 0, 0, colSpan: 2, margin: new Thickness(0, 0, 0, 16));
                Place(WifiPairCard, 0, 1, margin: new Thickness(0, 0, 8, 14));
                Place(WifiMicCard, 1, 1, margin: new Thickness(8, 0, 0, 14));

                BtCol0.Width = new GridLength(1, GridUnitType.Star);
                BtCol1.Width = new GridLength(0);
                Place(BtMainCard, 0, 0, margin: new Thickness(0, 0, 0, 16));
                Place(BtHelperCard, 0, 1, margin: new Thickness(0, 0, 0, 16));

                SettingsCol0.Width = new GridLength(1, GridUnitType.Star);
                SettingsCol1.Width = new GridLength(0);
                Place(DesignStudioCard, 0, 0, margin: new Thickness(0, 0, 0, 16));
                Place(SystemSettingsCard, 0, 1, margin: new Thickness(0, 0, 0, 16));
                break;

            default: // "stack" (Liquid Glass Studio)
                WifiCol0.Width = new GridLength(1, GridUnitType.Star);
                WifiCol1.Width = new GridLength(0);
                WifiCol2.Width = new GridLength(0);
                Place(WifiLinkCard, 0, 0, margin: new Thickness(0, 0, 0, 16));
                Place(WifiPairCard, 0, 1, margin: new Thickness(0, 0, 0, 16));
                Place(WifiMicCard, 0, 2, margin: new Thickness(0, 0, 0, 16));

                BtCol0.Width = new GridLength(1, GridUnitType.Star);
                BtCol1.Width = new GridLength(0);
                Place(BtMainCard, 0, 0, margin: new Thickness(0, 0, 0, 16));
                Place(BtHelperCard, 0, 1, margin: new Thickness(0, 0, 0, 16));

                SettingsCol0.Width = new GridLength(1, GridUnitType.Star);
                SettingsCol1.Width = new GridLength(0);
                Place(DesignStudioCard, 0, 0, margin: new Thickness(0, 0, 0, 16));
                Place(SystemSettingsCard, 0, 1, margin: new Thickness(0, 0, 0, 16));
                break;
        }
    }

    private void Latency_Click(object sender, RoutedEventArgs e)
    {
        var mode = LatencyLowRadio.IsChecked == true ? "Low"
            : LatencyStableRadio.IsChecked == true ? "Stable"
            : "Balanced";
        _settings.LatencyMode = mode;
        _wifi.LatencyMode = mode;
        _settings.Save();
    }

    private void Settings_Click(object sender, RoutedEventArgs e)
    {
        _settings.CloseToTray = CloseToTrayCheck.IsChecked == true;
        _settings.AutoStartReceiving = AutoStartCheck.IsChecked == true;
        _settings.AllowRemotePower = AllowRemotePowerCheck.IsChecked == true;
        _wifi.AllowRemotePower = _settings.AllowRemotePower;
        _settings.Save();

        SettingsMessage.Text = "";
        try
        {
            StartupRegistration.Set(StartWithWindowsCheck.IsChecked == true);
        }
        catch (Exception ex)
        {
            StartWithWindowsCheck.IsChecked = StartupRegistration.IsEnabled();
            SettingsMessage.Text = "COULD NOT CHANGE THE WINDOWS STARTUP SETTING: " + ex.Message;
        }
    }

    private async void DiscordSaveConnect_Click(object sender, RoutedEventArgs e)
    {
        _settings.DiscordClientId = DiscordClientIdBox.Text.Trim();
        _settings.DiscordClientSecret = DiscordClientSecretBox.Text.Trim();
        _discord.SetHotkeys(DiscordMuteKeyBox.Text, DiscordDeafenKeyBox.Text, DiscordStreamKeyBox.Text);
        _settings.Save();

        if (!string.IsNullOrEmpty(_settings.DiscordClientId) && !string.IsNullOrEmpty(_settings.DiscordClientSecret))
        {
            await _discord.ConnectRpcAsync();
        }
        else
        {
            DiscordRpcStatusText.Text = "SAVED HOTKEY (ENTER CLIENT ID + SECRET FOR VOICE ROSTER)";
        }
    }

    private async Task RefreshFirewallStatusAsync()
    {
        bool installed = await Task.Run(FirewallHelper.AreRulesInstalled);
        FirewallStatusText.Text = installed
            ? "FIREWALL RULES: INSTALLED (TCP 5530/5532, UDP 5531 ALLOWED)"
            : "FIREWALL RULES: NOT CONFIGURED YET";
        FirewallStatusText.Foreground = installed ? GreenBrush : (Brush)Application.Current.FindResource("AmberBrush");
        FirewallAddBtn.Content = installed ? "Re-Apply Firewall Exception" : "Add Firewall Exception";
        FirewallRemoveBtn.Visibility = installed ? Visibility.Visible : Visibility.Collapsed;
    }

    private async void FirewallAdd_Click(object sender, RoutedEventArgs e)
    {
        FirewallAddBtn.IsEnabled = false;
        SettingsMessage.Text = "";
        try
        {
            await FirewallHelper.AddRulesAsync();
            await RefreshFirewallStatusAsync();
        }
        catch (Win32Exception ex) when (ex.NativeErrorCode == 1223)
        {
            SettingsMessage.Text = "FIREWALL UPDATE WAS CANCELLED.";
        }
        catch (Exception ex)
        {
            SettingsMessage.Text = "FIREWALL ERROR: " + ex.Message;
        }
        finally
        {
            FirewallAddBtn.IsEnabled = true;
        }
    }

    private async void FirewallRemove_Click(object sender, RoutedEventArgs e)
    {
        FirewallRemoveBtn.IsEnabled = false;
        SettingsMessage.Text = "";
        try
        {
            await FirewallHelper.RemoveRulesAsync();
            await RefreshFirewallStatusAsync();
        }
        catch (Win32Exception ex) when (ex.NativeErrorCode == 1223)
        {
            SettingsMessage.Text = "FIREWALL REMOVAL WAS CANCELLED.";
        }
        catch (Exception ex)
        {
            SettingsMessage.Text = "FIREWALL ERROR: " + ex.Message;
        }
        finally
        {
            FirewallRemoveBtn.IsEnabled = true;
        }
    }

    // ---- Bluetooth ----
    private void OpenBtSettings_Click(object sender, RoutedEventArgs e) => OpenUrl("ms-settings:bluetooth");

    // ---- GitHub Auto-Updater ----
    private async void UpdateCheck_Click(object sender, RoutedEventArgs e) => await CheckForUpdatesAsync(silent: false);

    private void UpdateOpenPage_Click(object sender, RoutedEventArgs e) =>
        OpenUrl(_availableUpdate?.ReleaseUrl ?? UpdateService.ReleasesPageUrl);

    private void UpdateBannerDismiss_Click(object sender, RoutedEventArgs e) =>
        UpdateBanner.Visibility = Visibility.Collapsed;

    private async Task CheckForUpdatesAsync(bool silent)
    {
        if (_updateBusy) return;
        _updateBusy = true;
        UpdateCheckBtn.IsEnabled = false;
        if (!silent)
        {
            UpdateStatusText.Text = "Checking GitHub Releases…";
            UpdateNotesText.Visibility = Visibility.Collapsed;
        }

        try
        {
            if (silent) await Task.Delay(2500);
            var info = await UpdateService.CheckForUpdateAsync();
            if (info == null)
            {
                if (!silent) UpdateStatusText.Text = "Could not parse the latest release version.";
                return;
            }

            if (info.IsUpdateAvailable)
            {
                _availableUpdate = info;
                bool ready = info.IsAlreadyDownloaded;
                UpdateStatusText.Text = ready
                    ? $"{info.TagName} is already downloaded and ready to install."
                    : $"Update available: {info.TagName} (you have v{info.CurrentVersionText})";
                UpdateInstallBtn.Content = ready ? $"Install {info.TagName}" : $"Update to {info.TagName}";
                UpdateInstallBtn.Visibility = Visibility.Visible;

                if (!string.IsNullOrWhiteSpace(info.ReleaseNotes))
                {
                    var trimmed = info.ReleaseNotes.Length > 360
                        ? info.ReleaseNotes[..360].TrimEnd() + "…"
                        : info.ReleaseNotes;
                    UpdateNotesText.Text = trimmed;
                    UpdateNotesText.Visibility = Visibility.Visible;
                }

                BannerUpdateTitle.Text = ready
                    ? $"Audio Hub {info.TagName} ready to install"
                    : $"Audio Hub {info.TagName} is available";
                BannerUpdateSub.Text = ready
                    ? "Already downloaded on this PC · Click Install to restart."
                    : $"Installed: v{info.CurrentVersionText} · Click Update to download and restart automatically.";
                BannerUpdateBtn.Content = ready ? "Install" : "Update";
                UpdateBanner.Visibility = Visibility.Visible;
            }
            else
            {
                _availableUpdate = null;
                UpdateInstallBtn.Visibility = Visibility.Collapsed;
                UpdateBanner.Visibility = Visibility.Collapsed;
                UpdateNotesText.Visibility = Visibility.Collapsed;
                UpdateStatusText.Text = $"You're up to date (v{info.CurrentVersionText}).";
            }
        }
        catch (Exception ex)
        {
            if (!silent) UpdateStatusText.Text = "Update check failed: " + ex.Message;
        }
        finally
        {
            UpdateCheckBtn.IsEnabled = true;
            _updateBusy = false;
        }
    }

    private async void UpdateInstall_Click(object sender, RoutedEventArgs e)
    {
        if (_updateBusy) return;
        var info = _availableUpdate;
        if (info == null)
        {
            await CheckForUpdatesAsync(silent: false);
            return;
        }

        _updateBusy = true;
        UpdateInstallBtn.IsEnabled = false;
        BannerUpdateBtn.IsEnabled = false;
        UpdateCheckBtn.IsEnabled = false;
        UpdateProgressBar.Visibility = Visibility.Visible;
        UpdateProgressBar.Value = 0;

        // Jump to Settings tab if triggered from banner so the user sees live download progress.
        SyncNavigation(2);

        try
        {
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                UpdateProgressBar.Value = p.Percent;
                UpdateStatusText.Text = p.Status;
            });

            await UpdateService.DownloadAndApplyAsync(info, progress);

            // Helper script is running and waiting for this PID to exit.
            _exiting = true;
            Cleanup();
            Application.Current.Shutdown();
        }
        catch (Exception ex)
        {
            UpdateProgressBar.Visibility = Visibility.Collapsed;
            UpdateStatusText.Text = "Update failed: " + ex.Message;
            UpdateInstallBtn.IsEnabled = true;
            BannerUpdateBtn.IsEnabled = true;
            UpdateCheckBtn.IsEnabled = true;
            _updateBusy = false;
        }
    }

    private async Task RefreshDevicesAsync()
    {
        try
        {
            string? prevSelectedId = (DeviceList.SelectedItem as BluetoothDeviceItem)?.Id;
            BtMessage.Text = "Searching paired Bluetooth devices…";
            var warning = await _bt.GetAdapterWarningAsync();
            var list = await _bt.GetPairedDevicesAsync();
            _devices.Clear();
            foreach (var d in list) _devices.Add(d);

            if (!string.IsNullOrEmpty(prevSelectedId))
            {
                DeviceList.SelectedItem = _devices.FirstOrDefault(d => d.Id == prevSelectedId);
            }
            if (DeviceList.SelectedItem == null && _devices.Count > 0)
            {
                DeviceList.SelectedItem = _devices.FirstOrDefault(d => d.Status == "Connected") ?? _devices[0];
            }

            BtMessage.Text = warning ?? (_devices.Count == 0
                ? "No paired phones found. Click \"Windows BT Settings\" above to pair your phone first."
                : "");
            UpdateBtButton();
        }
        catch (Exception ex)
        {
            BtMessage.Text = "Bluetooth error: " + ex.Message;
        }
    }

    private async void Refresh_Click(object sender, RoutedEventArgs e) => await RefreshDevicesAsync();

    private void DeviceList_SelectionChanged(object sender, SelectionChangedEventArgs e) => UpdateBtButton();

    private BluetoothDeviceItem? _watched;

    /// <summary>Keeps the one Connect/Disconnect button and the status light in step with the selected device.</summary>
    private void UpdateBtButton()
    {
        var device = DeviceList.SelectedItem as BluetoothDeviceItem;

        if (!ReferenceEquals(_watched, device))
        {
            if (_watched != null) _watched.PropertyChanged -= OnWatchedChanged;
            _watched = device;
            if (_watched != null) _watched.PropertyChanged += OnWatchedChanged;
        }

        bool connected = device?.Status == "Connected";
        bool connecting = device?.Status == "Connecting…";
        bool disconnecting = device?.Status == "Disconnecting…";
        bool busy = connecting || disconnecting;
        BtToggle.Content = connecting ? "Connecting…"
            : disconnecting ? "Disconnecting…"
            : connected ? "Disconnect"
            : "Connect";
        BtToggle.IsEnabled = device != null && !busy;
        SetLight(LightBt, connected, GreenBrush);
        BtStatusLine.Text = device == null ? "SELECT A DEVICE"
            : connected ? $"CONNECTED: {device.Name}"
            : connecting ? "CONNECTING…"
            : disconnecting ? "DISCONNECTING…"
            : "NOT CONNECTED";
    }

    private void OnWatchedChanged(object? sender, PropertyChangedEventArgs e) => Dispatcher.BeginInvoke(UpdateBtButton);

    private async void BtToggle_Click(object sender, RoutedEventArgs e)
    {
        if (DeviceList.SelectedItem is not BluetoothDeviceItem device)
        {
            BtMessage.Text = "SELECT A DEVICE FIRST.";
            return;
        }

        if (device.Status == "Connected")
        {
            device.Status = "Disconnecting…";
            BtMessage.Text = "";
            try
            {
                await _bt.DisconnectAsync(device.Id);
            }
            finally
            {
                device.Status = "Paired";
            }
            return;
        }

        device.Status = "Connecting…";
        BtMessage.Text = "";
        try
        {
            await _bt.ConnectAsync(device.Id);
            device.Status = "Connected";
        }
        catch (Exception ex)
        {
            device.Status = "Paired";
            BtMessage.Text = ex.Message;
        }
    }

    private void SyncUiTimers()
    {
        bool visible = IsVisible && WindowState != WindowState.Minimized;
        if (visible)
        {
            if (!_cursorTimer.IsEnabled) _cursorTimer.Start();
            if (_auth.GetCode().State == CodeState.Active && !_codeTimer.IsEnabled) _codeTimer.Start();
        }
        else
        {
            _cursorTimer.Stop();
            _codeTimer.Stop();
        }
    }

    // ---- Pairing code ----
    private void NewCode_Click(object sender, RoutedEventArgs e)
    {
        PairMessage.Text = "";
        _auth.GenerateCode();
        UpdatePairing(refreshDevices: false);
    }

    private void Forget_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button { Tag: string id }) _auth.Forget(id);
        UpdatePairing(refreshDevices: true);
    }

    private void UpdatePairing(bool refreshDevices = false)
    {
        var info = _auth.GetCode();
        switch (info.State)
        {
            case CodeState.Active when info.Code is { Length: 6 } code:
                var left = info.ExpiresUtc - DateTime.UtcNow;
                if (left < TimeSpan.Zero) left = TimeSpan.Zero;
                CodeText.Text = $"{code[..3]} {code[3..]}";
                CodeInfoText.Text = $"VALID FOR {(int)left.TotalMinutes}:{left.Seconds:00} MORE";
                if (IsVisible && WindowState != WindowState.Minimized && !_codeTimer.IsEnabled) _codeTimer.Start();
                break;
            case CodeState.Locked:
                CodeText.Text = "--- ---";
                CodeInfoText.Text = "LOCKED AFTER TOO MANY WRONG TRIES. PRESS NEW CODE.";
                _codeTimer.Stop();
                break;
            case CodeState.Expired:
                CodeText.Text = "--- ---";
                CodeInfoText.Text = "CODE EXPIRED. PRESS NEW CODE.";
                _codeTimer.Stop();
                break;
            default:
                CodeText.Text = "--- ---";
                CodeInfoText.Text = "NO CODE. PRESS NEW CODE TO PAIR A PHONE.";
                _codeTimer.Stop();
                break;
        }

        if (refreshDevices)
        {
            var devices = _auth.Devices;
            PairedList.ItemsSource = devices.ToList();
            PairedEmpty.Visibility = devices.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        }
    }

    // ---- Wi-Fi ----
    private void WifiToggle_Click(object sender, RoutedEventArgs e)
    {
        if (_wifi.IsListening) _wifi.Stop();
        else StartWifi();
    }

    private void StartWifi()
    {
        try
        {
            AddressText.Text = FormatAddresses();
            _wifi.Start();
        }
        catch (SocketException ex)
        {
            WifiStatus.Text = "COULD NOT START: " + ex.Message;
        }
    }

    private void Volume_Changed(object sender, RoutedPropertyChangedEventArgs<double> e)
    {
        if (_wifi == null) return;
        float vol = (float)e.NewValue;
        _wifi.Volume = vol;
        if (VolumePercentText != null) VolumePercentText.Text = $"{(int)Math.Round(vol * 100)}%";
        if (IsLoaded)
        {
            _settings.AudioVolume = vol;
            _settings.Save();
        }
    }

    private static string FormatAddresses()
    {
        var addresses = WifiAudioReceiver.GetLocalAddresses().ToList();
        if (addresses.Count == 0) return "NO NETWORK CONNECTION FOUND";
        return string.Join(Environment.NewLine, addresses.Select(a => $"{a} : {WifiAudioReceiver.Port}"));
    }

    // ---- Phone microphone output device ----
    private void RefreshOutputs_Click(object sender, RoutedEventArgs e) => RefreshOutputs();

    private void RefreshOutputs()
    {
        _loadingOutputs = true;
        try
        {
            _outputs.Clear();
            foreach (var d in WifiAudioReceiver.GetOutputDevices()) _outputs.Add(d);

            // Use the saved choice if it still exists, otherwise pick the virtual cable automatically.
            var match = _outputs.FirstOrDefault(d => d.Id == _settings.MicDeviceId)
                        ?? _outputs.FirstOrDefault(IsVirtualCableInput);
            MicDeviceList.SelectedItem = match;
            _wifi.MicOutputDeviceId = match?.Id;
        }
        catch (Exception ex)
        {
            MicStatus.Text = "Could not list audio devices: " + ex.Message;
        }
        finally
        {
            _loadingOutputs = false;
        }

        UpdateCableStatus();
    }

    private void MicDevice_Changed(object sender, SelectionChangedEventArgs e)
    {
        if (_loadingOutputs) return;

        var id = (MicDeviceList.SelectedItem as OutputDeviceInfo)?.Id;
        _wifi.MicOutputDeviceId = id;
        _settings.MicDeviceId = id;
        _settings.Save();
        UpdateCableStatus();
    }

    private static bool IsVirtualCableInput(OutputDeviceInfo d) =>
        d.Name.Contains("CABLE Input", StringComparison.OrdinalIgnoreCase);

    private void UpdateCableStatus()
    {
        bool hasCable = _outputs.Any(IsVirtualCableInput);
        bool usingCable = MicDeviceList.SelectedItem is OutputDeviceInfo d && IsVirtualCableInput(d);

        CableBtn.Visibility = hasCable ? Visibility.Collapsed : Visibility.Visible;
        CableStatus.Text =
            !hasCable
                ? "No virtual microphone installed yet. Press the button to install one (about a minute), then restart the PC if Windows asks."
            : usingCable
                ? "Ready. In Discord, Zoom, OBS and other apps, choose \"CABLE Output\" as the microphone."
            : "Not using the virtual cable, so the phone microphone plays on the selected device. Select \"CABLE Input\" to use it as a microphone in other apps.";
    }

    private async void InstallCable_Click(object sender, RoutedEventArgs e)
    {
        CableBtn.IsEnabled = false;
        try
        {
            var progress = new Progress<string>(text => CableStatus.Text = text);
            await VirtualCableInstaller.InstallAsync(progress, CancellationToken.None);

            RefreshOutputs();
            if (!_outputs.Any(IsVirtualCableInput))
            {
                CableStatus.Text = "If the installer finished, restart the PC once so Windows shows the new device, then press Refresh.";
            }
        }
        catch (Win32Exception ex) when (ex.NativeErrorCode == 1223)
        {
            CableStatus.Text = "Installation was cancelled. Press the button to try again.";
        }
        catch (Exception ex)
        {
            CableStatus.Text = "Could not install automatically (" + ex.Message + "). Opening the download page instead.";
            OpenUrl("https://vb-audio.com/Cable/");
        }
        finally
        {
            CableBtn.IsEnabled = true;
        }
    }

    private static void OpenUrl(string url)
    {
        try
        {
            Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
        }
        catch
        {
            // No browser available.
        }
    }
}
