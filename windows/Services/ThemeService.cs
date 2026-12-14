using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media;

namespace AudioHub.Services;

public sealed record WindowsTheme(
    string Id,
    string Name,
    string Bg,
    string Panel,
    string Surface2,
    string Accent,
    string AccentDim,
    string Secondary,
    string SecondaryDim,
    string Red,
    string Text,
    string Muted,
    string LedOff,
    bool IsLight = false);

public sealed record WindowsDesignPreset(
    string Id,
    string Name,
    string Subtitle,
    string LayoutTag,
    string NavMode,           // "left-rail", "top-pill", "bottom-dock", "wide-split", "right-rail", "top-bleed", "editorial", "bottom-cyber"
    string GridMode,          // "stack", "bento-2col", "rack-3col", "split-pane", "matte-2col", "glass-2col", "hifi-deck", "cyber-2col"
    double CardRadius,
    double ButtonRadius,
    double BorderThickness,
    Thickness CardPadding,
    string DefaultGlass,      // "accent", "full", "matte"
    string DefaultPaletteId,
    string[] SignaturePalettes,
    bool UseMonoFont = false);

/// <summary>
/// Full modern Design System for Audio Hub Windows:
/// 8 distinct structural layout architectures, 14 curated dark &amp; light color palettes,
/// and 3 Liquid Glass material presets ("accent" Here &amp; There, "full", "matte").
/// </summary>
public static class ThemeService
{
    public static readonly IReadOnlyList<WindowsTheme> Themes = new[]
    {
        // Modern Dark & Glassy Palettes (P1 - P10)
        new WindowsTheme("glacier",   "Frosted Glacier",    "#070B14", "#111A2B", "#1A2740", "#38BDF8", "#164E63", "#7DD3FC", "#0E4A66", "#FB7185", "#F0F9FF", "#8BA6C4", "#152338"),
        new WindowsTheme("aurora",    "Liquid Aurora",      "#080B12", "#121B24", "#1A2836", "#2DD4BF", "#115E59", "#A78BFA", "#4C1D95", "#FB7185", "#ECFEFF", "#7FA3B0", "#13292D"),
        new WindowsTheme("vermilion", "Graphite Vermilion", "#111316", "#191C21", "#232830", "#FF5500", "#7C2D12", "#22C55E", "#14532D", "#EF4444", "#F4F1EA", "#8E95A3", "#23272F"),
        new WindowsTheme("champagne", "Champagne Gold",     "#0F0E0C", "#1A1815", "#26221D", "#E5B567", "#6E5220", "#6EE7B7", "#14533C", "#F87171", "#F6F3EC", "#9E9585", "#26221B"),
        new WindowsTheme("rose",      "Prism Rose Quartz",  "#100B12", "#1B1320", "#281B30", "#FB7185", "#7A1E36", "#FDBA74", "#7C3E12", "#F43F5E", "#FFF1F2", "#A78FA8", "#2B1929"),
        new WindowsTheme("cobalt",    "Electric Cobalt",    "#070A16", "#111936", "#1B264F", "#3B82F6", "#1D4ED8", "#60A5FA", "#1E3A8A", "#F43F5E", "#EFF6FF", "#7D95C4", "#152040"),
        new WindowsTheme("emerald",   "Velvet Emerald",     "#06100D", "#0E1F1A", "#152E27", "#10B981", "#065F46", "#A7F3D0", "#115E48", "#FB7185", "#ECFDF5", "#6FA392", "#112922"),
        new WindowsTheme("crimson",   "Crimson Carbon",     "#0D0A0C", "#191217", "#261B23", "#F43F5E", "#7F1D32", "#E2E8F0", "#475569", "#FF3B5C", "#FFF1F2", "#9D808C", "#291620"),
        new WindowsTheme("amethyst",  "Amethyst Mist",      "#0B0814", "#161128", "#221A3D", "#C084FC", "#581C87", "#818CF8", "#312E81", "#FB7185", "#F5F3FF", "#9787BA", "#211738"),
        new WindowsTheme("oled-ti",   "Pure OLED Titanium", "#000000", "#0E1014", "#191C24", "#E5E7EB", "#4B5563", "#38BDF8", "#0E4A66", "#F87171", "#FFFFFF", "#9CA3AF", "#181B22"),
        // Modern Frosted Light Modes (P11 - P12)
        new WindowsTheme("porcelain", "Porcelain Light",    "#EEF2F8", "#FFFFFF", "#E2E8F0", "#2563EB", "#93C5FD", "#0EA5E9", "#7DD3FC", "#DC2626", "#0F172A", "#64748B", "#CBD5E1", IsLight: true),
        new WindowsTheme("alabaster", "Alabaster Light",    "#F5F2EB", "#FFFFFF", "#E7E2D8", "#EA580C", "#FDBA74", "#059669", "#6EE7B7", "#DC2626", "#1C1917", "#78716C", "#D6D1C7", IsLight: true),
        // Modernized Signature Classic Palettes
        new WindowsTheme("matrix",    "Neo Matrix",         "#070B10", "#0F1722", "#162232", "#3DFF7F", "#0F5A2B", "#FFB000", "#6B4A00", "#FF4D4D", "#E6FFF0", "#7BA38B", "#12301D"),
        new WindowsTheme("vapor",     "Modern Vaporwave",   "#10071A", "#1B0F2E", "#291745", "#FF6EC7", "#6B1F54", "#00F0FF", "#0A5A66", "#FF4D6D", "#FFE5F7", "#A37BB5", "#2B133D")
    };

    public static readonly IReadOnlyList<WindowsDesignPreset> Designs = new[]
    {
        new WindowsDesignPreset(
            "liquid-studio", "Liquid Glass Studio",
            "Floating left glass sidebar rail, spacious single-column flow & specular rims",
            "Left Rail · Airy Stack",
            "left-rail", "stack", 16, 12, 1.3, new Thickness(22, 20, 22, 20), "accent", "glacier",
            new[] { "glacier", "aurora", "amethyst", "porcelain" }),

        new WindowsDesignPreset(
            "bento-deck", "Bento Command Deck",
            "Top floating pill navigation with compact 2-column Bento dashboard cards",
            "Top Bar · 2-Col Bento",
            "top-pill", "bento-2col", 14, 10, 1.1, new Thickness(16, 14, 16, 14), "accent", "aurora",
            new[] { "aurora", "cobalt", "emerald", "porcelain" }),

        new WindowsDesignPreset(
            "pro-console", "Pro Mixer Console",
            "Bottom transport dock with 3-column hardware DAW rack strips side-by-side",
            "Bottom Dock · 3-Col Rack",
            "bottom-dock", "rack-3col", 10, 8, 1.4, new Thickness(15, 14, 15, 14), "accent", "rose",
            new[] { "rose", "crimson", "vermilion", "oled-ti" }),

        new WindowsDesignPreset(
            "zen-split", "Zen Spatial Split",
            "Wide editorial left pane with asymmetric 60/40 dual-column workspace",
            "Wide Split · 60/40 Panes",
            "wide-split", "split-pane", 18, 16, 0.9, new Thickness(24, 20, 24, 20), "accent", "champagne",
            new[] { "champagne", "alabaster", "oled-ti", "glacier" }),

        new WindowsDesignPreset(
            "studio-hardware", "Studio Hardware",
            "Right-hand hardware control rail with crisp matte Braun / TE 2-col grid",
            "Right Rail · Matte Grid",
            "right-rail", "matte-2col", 6, 4, 1.8, new Thickness(16, 14, 16, 14), "matte", "vermilion",
            new[] { "vermilion", "oled-ti", "alabaster", "champagne" }),

        new WindowsDesignPreset(
            "obsidian-glass", "Obsidian Glass",
            "Full-bleed top glass header + translucent 2-column Full Glass cards",
            "Top Header · Full Glass",
            "top-bleed", "glass-2col", 15, 12, 1.3, new Thickness(18, 16, 18, 16), "full", "cobalt",
            new[] { "cobalt", "glacier", "amethyst", "porcelain" }),

        new WindowsDesignPreset(
            "midnight-acoustic", "Midnight Acoustic",
            "Compact left editorial rail + Hi-Fi mastering hero deck & 2-col modules",
            "Compact Rail · Hi-Fi Deck",
            "editorial", "hifi-deck", 12, 10, 0.9, new Thickness(20, 18, 20, 18), "accent", "champagne",
            new[] { "champagne", "emerald", "rose", "alabaster" }),

        new WindowsDesignPreset(
            "neo-cyber", "Neo-Cyber Modern",
            "Bottom cyber terminal dock, monospace Consolas typography & glowing sharp grid",
            "Bottom Cyber · Mono HUD",
            "bottom-cyber", "cyber-2col", 3, 2, 1.8, new Thickness(16, 14, 16, 14), "accent", "matrix",
            new[] { "matrix", "vapor", "aurora", "crimson" },
            UseMonoFont: true)
    };

    public static WindowsDesignPreset GetDesign(string? id) =>
        Designs.FirstOrDefault(d => d.Id == id) ?? Designs[0];

    public static WindowsTheme GetTheme(string? id)
    {
        string mapped = (id ?? "").ToLowerInvariant() switch
        {
            "amber" => "champagne",
            "cyan" => "glacier",
            "purple" => "amethyst",
            "solar" => "vermilion",
            "mint" => "emerald",
            "mono" => "oled-ti",
            _ => id ?? "glacier"
        };
        return Themes.FirstOrDefault(x => x.Id == mapped) ?? Themes[0];
    }

    public static Color ParseColor(string hex, byte alpha = 255)
    {
        var c = (Color)ColorConverter.ConvertFromString(hex);
        return Color.FromArgb(alpha, c.R, c.G, c.B);
    }

    public static void Apply(string designId, string themeId, string glassMode, bool oledBlack, Window? window = null)
    {
        var d = GetDesign(designId);
        var t = GetTheme(themeId);
        string glass = glassMode is "accent" or "full" or "matte" ? glassMode : d.DefaultGlass;
        bool effectiveOled = oledBlack && !t.IsLight;
        var res = Application.Current.Resources;

        Color bg = effectiveOled ? Colors.Black : ParseColor(t.Bg);
        Color panel = effectiveOled ? ParseColor("#0D1016") : ParseColor(t.Panel);
        Color surf2 = effectiveOled ? ParseColor("#161B24") : ParseColor(t.Surface2);
        Color accent = ParseColor(t.Accent);
        Color accentDim = ParseColor(t.AccentDim);
        Color sec = ParseColor(t.Secondary);
        Color secDim = ParseColor(t.SecondaryDim);
        Color red = ParseColor(t.Red);
        Color text = ParseColor(t.Text);
        Color muted = ParseColor(t.Muted);
        Color ledOff = effectiveOled ? ParseColor("#171C24") : ParseColor(t.LedOff);

        double lum = (0.299 * accent.R + 0.587 * accent.G + 0.114 * accent.B) / 255.0;
        Color onAccent = lum > 0.56 ? ParseColor("#090C10") : Colors.White;

        SetBrush(res, "BgBrush", bg);
        SetBrush(res, "PanelBrush", panel);
        SetBrush(res, "Surface2Brush", surf2);
        SetBrush(res, "GreenBrush", accent);
        SetBrush(res, "GreenDimBrush", accentDim);
        SetBrush(res, "AmberBrush", sec);
        SetBrush(res, "AmberDimBrush", secDim);
        SetBrush(res, "RedBrush", red);
        SetBrush(res, "TextBrush", text);
        SetBrush(res, "MutedBrush", muted);
        SetBrush(res, "LedOffBrush", ledOff);
        SetBrush(res, "BlackBrush", onAccent);
        SetBrush(res, "InputBgBrush", t.IsLight ? ParseColor("#F8FAFC") : Color.FromArgb(220, bg.R, bg.G, bg.B));

        // Ambient Window Backdrop
        if (glass == "matte" || effectiveOled)
        {
            res["WindowBgBrush"] = new SolidColorBrush(bg);
        }
        else
        {
            byte auraA = glass == "full" ? (byte)(t.IsLight ? 40 : 48) : (byte)(t.IsLight ? 24 : 28);
            var aura = new LinearGradientBrush
            {
                StartPoint = new Point(0, 0),
                EndPoint = new Point(1, 1)
            };
            aura.GradientStops.Add(new GradientStop(Blend(bg, accent, auraA / 255.0), 0.0));
            aura.GradientStops.Add(new GradientStop(bg, 0.52));
            aura.GradientStops.Add(new GradientStop(Blend(bg, sec, (auraA * 0.85) / 255.0), 1.0));
            res["WindowBgBrush"] = aura;
        }

        // Panel Surface Brush
        if (glass == "full")
        {
            var gPanel = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(0, 1) };
            if (t.IsLight)
            {
                gPanel.GradientStops.Add(new GradientStop(Color.FromArgb(225, 255, 255, 255), 0.0));
                gPanel.GradientStops.Add(new GradientStop(Color.FromArgb(190, 241, 245, 249), 1.0));
            }
            else
            {
                gPanel.GradientStops.Add(new GradientStop(Color.FromArgb(215, (byte)Math.Min(255, panel.R + 18), (byte)Math.Min(255, panel.G + 20), (byte)Math.Min(255, panel.B + 26)), 0.0));
                gPanel.GradientStops.Add(new GradientStop(Color.FromArgb(192, panel.R, panel.G, panel.B), 1.0));
            }
            res["PanelSurfaceBrush"] = gPanel;
        }
        else
        {
            res["PanelSurfaceBrush"] = new SolidColorBrush(panel);
        }

        // Liquid Glass Chrome & Borders (also respects Neo-Cyber neon rims & Studio Hardware thick matte rims)
        if (d.Id == "neo-cyber")
        {
            var neonRim = new SolidColorBrush(Color.FromArgb(200, accent.R, accent.G, accent.B));
            res["GlassChromeBrush"] = new SolidColorBrush(Color.FromArgb(236, panel.R, panel.G, panel.B));
            res["GlassBorderBrush"] = neonRim;
            res["PanelBorderBrush"] = new SolidColorBrush(Color.FromArgb(135, accent.R, accent.G, accent.B));
        }
        else if (glass == "matte")
        {
            var matteRim = new SolidColorBrush(t.IsLight ? Color.FromArgb(65, 15, 23, 42) : Color.FromArgb(80, 255, 255, 255));
            res["GlassChromeBrush"] = new SolidColorBrush(panel);
            res["GlassBorderBrush"] = matteRim;
            res["PanelBorderBrush"] = matteRim;
        }
        else
        {
            var chrome = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(0, 1) };
            if (t.IsLight)
            {
                chrome.GradientStops.Add(new GradientStop(Color.FromArgb(238, 255, 255, 255), 0.0));
                chrome.GradientStops.Add(new GradientStop(Color.FromArgb(204, 241, 245, 252), 1.0));
            }
            else
            {
                chrome.GradientStops.Add(new GradientStop(Color.FromArgb(218, (byte)Math.Min(255, panel.R + 26), (byte)Math.Min(255, panel.G + 30), (byte)Math.Min(255, panel.B + 40)), 0.0));
                chrome.GradientStops.Add(new GradientStop(Color.FromArgb(198, panel.R, panel.G, panel.B), 1.0));
            }
            res["GlassChromeBrush"] = chrome;

            var specRim = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 1) };
            specRim.GradientStops.Add(new GradientStop(t.IsLight ? Color.FromArgb(190, 255, 255, 255) : Color.FromArgb(135, 255, 255, 255), 0.0));
            specRim.GradientStops.Add(new GradientStop(Color.FromArgb(95, accent.R, accent.G, accent.B), 0.45));
            specRim.GradientStops.Add(new GradientStop(t.IsLight ? Color.FromArgb(45, 15, 23, 42) : Color.FromArgb(35, 255, 255, 255), 1.0));
            res["GlassBorderBrush"] = specRim;

            res["PanelBorderBrush"] = glass == "full"
                ? specRim
                : new SolidColorBrush(t.IsLight ? Color.FromArgb(38, 15, 23, 42) : Color.FromArgb(52, 255, 255, 255));
        }

        // Dynamic geometry, border thickness, padding & typography tokens
        res["CardCornerRadius"] = new CornerRadius(d.CardRadius);
        res["BtnCornerRadius"] = new CornerRadius(d.ButtonRadius);
        res["PillCornerRadius"] = new CornerRadius(d.UseMonoFont ? 3 : Math.Max(d.ButtonRadius, 14));
        res["PanelBorderThickness"] = new Thickness(d.BorderThickness);
        res["PanelPadding"] = d.CardPadding;
        res["UiFontFamily"] = new FontFamily(d.UseMonoFont ? "Consolas" : "Segoe UI Variable Display, Segoe UI");

        res["AccentSoftBrush"] = new SolidColorBrush(Color.FromArgb(t.IsLight ? (byte)36 : (byte)44, accent.R, accent.G, accent.B));
        res["SoftShadowColor"] = t.IsLight ? Color.FromArgb(36, 15, 23, 42) : Color.FromArgb(120, 0, 0, 0);

        if (window != null)
        {
            ApplyDwmWindowChrome(window, !t.IsLight);
        }
    }

    private static Color Blend(Color baseColor, Color tint, double amount)
    {
        byte r = (byte)Math.Clamp(baseColor.R + (tint.R - baseColor.R) * amount, 0, 255);
        byte g = (byte)Math.Clamp(baseColor.G + (tint.G - baseColor.G) * amount, 0, 255);
        byte b = (byte)Math.Clamp(baseColor.B + (tint.B - baseColor.B) * amount, 0, 255);
        return Color.FromRgb(r, g, b);
    }

    private static void SetBrush(ResourceDictionary res, string key, Color color)
    {
        if (res[key] is SolidColorBrush b && !b.IsFrozen)
            b.Color = color;
        else
            res[key] = new SolidColorBrush(color);
    }

    private static void ApplyDwmWindowChrome(Window window, bool darkTitleBar)
    {
        try
        {
            var hwnd = new WindowInteropHelper(window).Handle;
            if (hwnd == IntPtr.Zero) return;
            int dark = darkTitleBar ? 1 : 0;
            DwmSetWindowAttribute(hwnd, 20, ref dark, sizeof(int));
        }
        catch { }
    }

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);
}
