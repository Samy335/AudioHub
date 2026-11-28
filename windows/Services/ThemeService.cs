using System.Windows;
using System.Windows.Media;

namespace AudioHub.Services;

public sealed record WindowsTheme(
    string Id,
    string Name,
    string Bg,
    string Panel,
    string Accent,
    string AccentDim,
    string Secondary,
    string SecondaryDim,
    string Red,
    string Text,
    string Muted,
    string LedOff);

/// <summary>
/// Same 10 curated retro palettes as the Android app. Mutates WPF's live SolidColorBrush
/// resources in place so the entire Windows UI switches colors instantaneously.
/// </summary>
public static class ThemeService
{
    public static readonly IReadOnlyList<WindowsTheme> Themes = new[]
    {
        new WindowsTheme("matrix", "MATRIX GREEN", "#070B10", "#0E1520", "#3DFF7F", "#0F5A2B", "#FFB000", "#6B4A00", "#FF4D4D", "#CFFFE0", "#5F8F70", "#12301D"),
        new WindowsTheme("amber", "AMBER CRT", "#0D0904", "#1A1208", "#FFB000", "#6B4A00", "#FFE082", "#6E5A1E", "#FF5252", "#FFF0CC", "#9E7A38", "#2E2009"),
        new WindowsTheme("cyan", "CYBER CYAN", "#050A14", "#0C1628", "#00E5FF", "#0A4E66", "#B388FF", "#4B2C7A", "#FF4081", "#D6FAFF", "#4D8899", "#0B2633"),
        new WindowsTheme("crimson", "CRIMSON SYNTH", "#0F060A", "#1C0B13", "#FF3D71", "#6E132D", "#FFB000", "#6B4A00", "#FF1744", "#FFDCE6", "#995266", "#33101B"),
        new WindowsTheme("vapor", "VAPORWAVE", "#10071A", "#1B0D2B", "#FF6EC7", "#6B1F54", "#00F0FF", "#0A5A66", "#FF4D6D", "#FFE5F7", "#9B6BAA", "#2B133D"),
        new WindowsTheme("purple", "ULTRAVIOLET", "#0A0714", "#140E26", "#C084FC", "#4C1D95", "#38BDF8", "#124E6E", "#FB7185", "#EDE9FE", "#8B74B5", "#231640"),
        new WindowsTheme("solar", "SOLAR ORANGE", "#120A05", "#1F120A", "#FF7A18", "#6E3208", "#FFD166", "#6B5218", "#FF3B30", "#FFE8D6", "#A36E4B", "#331B0B"),
        new WindowsTheme("mint", "EMERALD MINT", "#041010", "#091E1E", "#2DD4BF", "#115E59", "#A7F3D0", "#2A6B52", "#FB7185", "#CCFBF1", "#4C8E87", "#0D2F2D"),
        new WindowsTheme("cobalt", "COBALT BLUE", "#060B17", "#0E1830", "#4F8BFF", "#1D3F80", "#60D5FF", "#165573", "#FF5C77", "#DBEAFE", "#5B7AB0", "#122244"),
        new WindowsTheme("mono", "ICE MONO", "#08090B", "#13161B", "#F0F4F8", "#475569", "#94A3B8", "#334155", "#FF5555", "#E2E8F0", "#64748B", "#1E242B")
    };

    public static void Apply(string themeId, bool oledBlack)
    {
        var t = Themes.FirstOrDefault(x => x.Id == themeId) ?? Themes[0];
        var res = Application.Current.Resources;

        SetBrush(res, "BgBrush", oledBlack ? "#000000" : t.Bg);
        SetBrush(res, "PanelBrush", oledBlack ? "#090B0E" : t.Panel);
        SetBrush(res, "GreenBrush", t.Accent);
        SetBrush(res, "GreenDimBrush", t.AccentDim);
        SetBrush(res, "AmberBrush", t.Secondary);
        SetBrush(res, "AmberDimBrush", t.SecondaryDim);
        SetBrush(res, "RedBrush", t.Red);
        SetBrush(res, "TextBrush", t.Text);
        SetBrush(res, "MutedBrush", t.Muted);
        SetBrush(res, "LedOffBrush", oledBlack ? "#14181E" : t.LedOff);
    }

    private static void SetBrush(ResourceDictionary res, string key, string hex)
    {
        if (res[key] is SolidColorBrush b && !b.IsFrozen)
        {
            b.Color = (Color)ColorConverter.ConvertFromString(hex);
        }
    }
}
