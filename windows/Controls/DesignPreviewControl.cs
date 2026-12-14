using System.Globalization;
using System.Windows;
using System.Windows.Media;
using AudioHub.Services;

namespace AudioHub.Controls;

/// <summary>
/// Live interactive vector preview of all 8 Design Architectures + 14 Color Palettes + 3 Liquid Glass modes
/// inside Windows Settings before clicking Apply Design. Redraws strictly on selection change.
/// </summary>
public sealed class DesignPreviewControl : FrameworkElement
{
    private string _designId = "liquid-studio";
    private string _themeId = "glacier";
    private string _glassMode = "accent";
    private bool _oledBlack;

    public void UpdatePreview(string designId, string themeId, string glassMode, bool oledBlack)
    {
        _designId = designId;
        _themeId = themeId;
        _glassMode = glassMode;
        _oledBlack = oledBlack;
        InvalidateVisual();
    }

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth;
        double h = ActualHeight;
        if (w < 80 || h < 60) return;

        var d = ThemeService.GetDesign(_designId);
        var t = ThemeService.GetTheme(_themeId);
        bool oled = _oledBlack && !t.IsLight;
        Color bg = oled ? Colors.Black : ThemeService.ParseColor(t.Bg);
        Color panel = oled ? ThemeService.ParseColor("#0E1117") : ThemeService.ParseColor(t.Panel);
        Color surf2 = oled ? ThemeService.ParseColor("#181D27") : ThemeService.ParseColor(t.Surface2);
        Color acc = ThemeService.ParseColor(t.Accent);
        Color sec = ThemeService.ParseColor(t.Secondary);
        Color txt = ThemeService.ParseColor(t.Text);
        Color mut = ThemeService.ParseColor(t.Muted);

        double lum = (0.299 * acc.R + 0.587 * acc.G + 0.114 * acc.B) / 255.0;
        Color onAcc = lum > 0.56 ? ThemeService.ParseColor("#080B10") : Colors.White;

        var clip = new RectangleGeometry(new Rect(0, 0, w, h), 14, 14);
        dc.PushClip(clip);

        dc.DrawRectangle(new SolidColorBrush(bg), null, new Rect(0, 0, w, h));
        if (_glassMode != "matte" && !oled)
        {
            byte a1 = (byte)(_glassMode == "full" ? (t.IsLight ? 55 : 68) : (t.IsLight ? 35 : 40));
            var g1 = new RadialGradientBrush(Color.FromArgb(a1, acc.R, acc.G, acc.B), Color.FromArgb(0, acc.R, acc.G, acc.B));
            dc.DrawEllipse(g1, null, new Point(w * 0.25, h * 0.25), w * 0.35, h * 0.55);

            var g2 = new RadialGradientBrush(Color.FromArgb((byte)(a1 * 0.8), sec.R, sec.G, sec.B), Color.FromArgb(0, sec.R, sec.G, sec.B));
            dc.DrawEllipse(g2, null, new Point(w * 0.80, h * 0.78), w * 0.34, h * 0.55);
        }

        double rad = d.UseMonoFont ? 2.5 : Math.Clamp(d.CardRadius * 0.65, 4, 13);
        var bTxt = new SolidColorBrush(txt);
        var bMut = new SolidColorBrush(mut);
        var bAcc = new SolidColorBrush(acc);
        var bSec = new SolidColorBrush(sec);
        var bOnAcc = new SolidColorBrush(onAcc);
        var bSurf2 = new SolidColorBrush(surf2);
        var dpi = VisualTreeHelper.GetDpi(this).PixelsPerDip;
        var fontFam = new FontFamily(d.UseMonoFont ? "Consolas" : "Segoe UI");

        void DrawSurface(Rect r, double corner, bool isGlassChrome)
        {
            bool useGlass = _glassMode == "full" || (_glassMode == "accent" && isGlassChrome);
            Brush fill;
            Pen pen;
            if (d.Id == "neo-cyber")
            {
                fill = new SolidColorBrush(Color.FromArgb(230, panel.R, panel.G, panel.B));
                pen = new Pen(new SolidColorBrush(Color.FromArgb(190, acc.R, acc.G, acc.B)), 1.4);
            }
            else if (useGlass)
            {
                var lg = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(0, 1) };
                if (t.IsLight)
                {
                    lg.GradientStops.Add(new GradientStop(Color.FromArgb(230, 255, 255, 255), 0));
                    lg.GradientStops.Add(new GradientStop(Color.FromArgb(190, 238, 242, 249), 1));
                }
                else
                {
                    lg.GradientStops.Add(new GradientStop(Color.FromArgb(215, (byte)Math.Min(255, panel.R + 24), (byte)Math.Min(255, panel.G + 28), (byte)Math.Min(255, panel.B + 36)), 0));
                    lg.GradientStops.Add(new GradientStop(Color.FromArgb(185, panel.R, panel.G, panel.B), 1));
                }
                fill = lg;
                var rim = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 1) };
                rim.GradientStops.Add(new GradientStop(t.IsLight ? Color.FromArgb(200, 255, 255, 255) : Color.FromArgb(150, 255, 255, 255), 0));
                rim.GradientStops.Add(new GradientStop(Color.FromArgb(95, acc.R, acc.G, acc.B), 0.5));
                rim.GradientStops.Add(new GradientStop(t.IsLight ? Color.FromArgb(40, 15, 23, 42) : Color.FromArgb(35, 255, 255, 255), 1));
                pen = new Pen(rim, 1.25);
            }
            else
            {
                fill = new SolidColorBrush(panel);
                pen = new Pen(new SolidColorBrush(t.IsLight ? Color.FromArgb(55, 15, 23, 42) : Color.FromArgb(65, 255, 255, 255)), d.BorderThickness * 0.8);
            }
            dc.DrawRoundedRectangle(fill, pen, r, corner, corner);
        }

        void DrawText(string text, double x, double y, double size, Brush brush, bool bold = false)
        {
            var ft = new FormattedText(
                text, CultureInfo.InvariantCulture, FlowDirection.LeftToRight,
                new Typeface(fontFam, FontStyles.Normal, bold ? FontWeights.Bold : FontWeights.Normal, FontStretches.Normal),
                size, brush, dpi);
            dc.DrawText(ft, new Point(x, y));
        }

        void DrawHorizNav(double x, double y, double navW, double corner, bool isCyber)
        {
            DrawSurface(new Rect(x, y, navW, 28), corner, isGlassChrome: true);
            DrawText(isCyber ? "AUDIO_HUB _" : "Audio Hub", x + 12, y + 7, 10.5, isCyber ? bAcc : bTxt, bold: true);
            string[] pills = { "Bluetooth", "Wi-Fi", "Settings" };
            double px = x + 114;
            for (int i = 0; i < pills.Length; i++)
            {
                if (i == 1)
                {
                    dc.DrawRoundedRectangle(bAcc, null, new Rect(px, y + 4, 54, 20), isCyber ? 2 : 10, isCyber ? 2 : 10);
                    DrawText(pills[i], px + 12, y + 7, 9, bOnAcc, bold: true);
                }
                else
                {
                    DrawText(pills[i], px + 6, y + 7, 9, bMut);
                }
                px += 66;
            }
            dc.DrawRoundedRectangle(new SolidColorBrush(Color.FromArgb(48, sec.R, sec.G, sec.B)), null, new Rect(x + navW - 50, y + 5, 40, 18), 9, 9);
            DrawText("LIVE", x + navW - 41, y + 8, 8.5, bSec, bold: true);
        }

        void DrawSideNav(double x, double width, double corner)
        {
            DrawSurface(new Rect(x, 12, width, h - 24), corner, isGlassChrome: true);
            DrawText("Audio Hub", x + 10, 22, 11, bTxt, bold: true);
            dc.DrawRoundedRectangle(new SolidColorBrush(Color.FromArgb(46, acc.R, acc.G, acc.B)), null, new Rect(x + 8, 46, width - 16, 22), Math.Min(corner, 8), Math.Min(corner, 8));
            dc.DrawRoundedRectangle(bAcc, null, new Rect(x + 8, 50, 3, 14), 1.5, 1.5);
            DrawText("Wi-Fi Link", x + 18, 50, 9, bAcc, bold: true);
            DrawText("Bluetooth", x + 18, 77, 9, bMut);
            DrawText("Settings", x + 18, 101, 9, bMut);
        }

        switch (d.Id)
        {
            case "pro-console": // Bottom Dock + 3-Column Hardware Rack Strips
            {
                double colGap = 10;
                double colW = (w - 28 - colGap * 2) / 3;
                string[] titles = { "WI-FI LINK", "PAIR CODE", "PHONE MIC" };
                for (int i = 0; i < 3; i++)
                {
                    double cx = 14 + i * (colW + colGap);
                    var r = new Rect(cx, 12, colW, h - 54);
                    DrawSurface(r, rad, isGlassChrome: i == 0);
                    DrawText(titles[i], cx + 10, 20, 8.5, i == 1 ? bSec : bAcc, bold: true);
                    if (i == 0)
                    {
                        DrawMiniPacman(dc, cx + 10, 46, colW - 20, acc, txt);
                        dc.DrawRoundedRectangle(bAcc, null, new Rect(cx + 10, r.Bottom - 26, colW - 20, 16), 5, 5);
                        DrawText("Listening", cx + 28, r.Bottom - 24, 8.5, bOnAcc, bold: true);
                    }
                    else if (i == 1)
                    {
                        dc.DrawRoundedRectangle(bSurf2, null, new Rect(cx + 10, 44, colW - 20, 32), 6, 6);
                        DrawText("482 917", cx + 20, 52, 13, bSec, bold: true);
                    }
                    else
                    {
                        dc.DrawRoundedRectangle(bSurf2, null, new Rect(cx + 10, 46, colW - 20, 8), 4, 4);
                        dc.DrawRoundedRectangle(bAcc, null, new Rect(cx + 10, 46, (colW - 20) * 0.72, 8), 4, 4);
                    }
                }
                DrawHorizNav(14, h - 38, w - 28, 12, isCyber: false);
                break;
            }
            case "neo-cyber": // Bottom Cyber Dock + Sharp 2-Column Cyber HUD Grid
            {
                double colW = (w - 38) / 2;
                DrawSurface(new Rect(14, 12, colW, h - 54), 3, isGlassChrome: true);
                DrawText("LINK // 5530", 24, 20, 8.5, bAcc, bold: true);
                DrawMiniPacman(dc, 24, 44, colW - 20, acc, txt);
                dc.DrawRoundedRectangle(bAcc, null, new Rect(24, 72, colW - 20, 18), 2, 2);
                DrawText("[ RECEIVING ]", 42, 75, 8.5, bOnAcc, bold: true);

                DrawSurface(new Rect(24 + colW, 12, colW, 64), 3, isGlassChrome: false);
                DrawText("PAIR // 482 917", 34 + colW, 20, 11, bSec, bold: true);
                DrawText("HMAC-SHA256", 34 + colW, 42, 8.5, bMut);

                DrawSurface(new Rect(24 + colW, 84, colW, h - 126), 3, isGlassChrome: false);
                DrawText("MIC // VB-CABLE", 34 + colW, 92, 8.5, bMut, bold: true);
                DrawHorizNav(10, h - 36, w - 20, 3, isCyber: true);
                break;
            }
            case "studio-hardware": // Right-Hand Tactile Rail + Matte 2-Col Grid
            {
                double railW = 108;
                DrawSideNav(w - 14 - railW, railW, 6);
                double mw = w - railW - 40;
                double half = (mw - 10) / 2;
                DrawSurface(new Rect(14, 12, half, 86), 5, isGlassChrome: false);
                DrawText("01 · LINK", 24, 22, 8.5, bAcc, bold: true);
                dc.DrawRoundedRectangle(bAcc, null, new Rect(24, 62, half - 20, 18), 3, 3);

                DrawSurface(new Rect(24 + half, 12, half, 86), 5, isGlassChrome: false);
                DrawText("02 · PAIR", 34 + half, 22, 8.5, bSec, bold: true);
                DrawText("482 917", 34 + half, 46, 13, bTxt, bold: true);

                DrawSurface(new Rect(14, 106, mw, h - 118), 5, isGlassChrome: false);
                DrawText("03 · VIRTUAL MIC", 24, 116, 8.5, bMut, bold: true);
                DrawMiniPacman(dc, 24, 142, mw - 20, acc, txt);
                break;
            }
            case "bento-deck":
            case "obsidian-glass": // Top Bar + 2-Column Symmetric Bento / Full Glass Grid
            {
                bool bleed = d.Id == "obsidian-glass";
                DrawHorizNav(bleed ? 6 : 14, bleed ? 6 : 12, bleed ? w - 12 : w - 28, bleed ? 10 : 15, isCyber: false);
                double colW = (w - 38) / 2;
                double topY = bleed ? 42 : 50;
                DrawSurface(new Rect(14, topY, colW, 74), rad, isGlassChrome: bleed);
                DrawText("WI-FI LINK", 24, topY + 8, 8.5, bAcc, bold: true);
                dc.DrawRoundedRectangle(bSurf2, null, new Rect(24, topY + 28, colW - 20, 8), 4, 4);
                dc.DrawRoundedRectangle(bAcc, null, new Rect(24, topY + 28, (colW - 20) * 0.72, 8), 4, 4);

                DrawSurface(new Rect(24 + colW, topY, colW, 74), rad, isGlassChrome: true);
                DrawText("PAIRING CODE", 34 + colW, topY + 8, 8.5, bSec, bold: true);
                DrawText("482 917", 34 + colW, topY + 28, 15, bTxt, bold: true);

                DrawSurface(new Rect(14, topY + 82, w - 28, h - topY - 94), rad, isGlassChrome: bleed);
                DrawText("PHONE MICROPHONE & STREAM", 24, topY + 90, 8.5, bMut, bold: true);
                DrawMiniPacman(dc, 24, topY + 110, w - 48, acc, txt);
                break;
            }
            case "zen-split": // Wide Split Sidebar + Asymmetric 60/40 Dual-Pane Workspace
            {
                double railW = 122;
                DrawSideNav(14, railW, 16);
                double mx = 14 + railW + 12;
                double mw = w - mx - 14;
                double leftW = mw * 0.58;
                double rightW = mw - leftW - 10;
                DrawSurface(new Rect(mx, 12, leftW, h - 24), 16, isGlassChrome: true);
                DrawText("PRIMARY LINK", mx + 12, 22, 8.5, bAcc, bold: true);
                DrawMiniPacman(dc, mx + 12, 52, leftW - 24, acc, txt);
                dc.DrawRoundedRectangle(bAcc, null, new Rect(mx + 12, h - 42, leftW - 24, 18), 9, 9);

                DrawSurface(new Rect(mx + leftW + 10, 12, rightW, (h - 32) / 2), 16, isGlassChrome: false);
                DrawText("482 917", mx + leftW + 22, 36, 13, bSec, bold: true);
                DrawSurface(new Rect(mx + leftW + 10, 20 + (h - 32) / 2, rightW, (h - 32) / 2), 16, isGlassChrome: false);
                DrawText("MIC OUT", mx + leftW + 22, 30 + (h - 32) / 2, 8.5, bMut, bold: true);
                break;
            }
            case "midnight-acoustic": // Editorial Left Rail + Hero Top Card + 2-Col Deck Underneath
            {
                double railW = 102;
                DrawSideNav(14, railW, 12);
                double mx = 14 + railW + 12;
                double mw = w - mx - 14;
                DrawSurface(new Rect(mx, 12, mw, 78), rad, isGlassChrome: true);
                DrawText("MASTER RECEIVER · HI-FI", mx + 12, 20, 8.5, bAcc, bold: true);
                DrawMiniPacman(dc, mx + 12, 46, mw - 24, acc, txt);

                double colW = (mw - 10) / 2;
                DrawSurface(new Rect(mx, 98, colW, h - 110), rad, isGlassChrome: false);
                DrawText("482 917", mx + 14, 122, 13, bSec, bold: true);
                DrawSurface(new Rect(mx + colW + 10, 98, colW, h - 110), rad, isGlassChrome: false);
                DrawText("CABLE IN", mx + colW + 24, 122, 9.5, bMut, bold: true);
                break;
            }
            default: // liquid-studio: Floating Left Rail + Wide Single-Column Airy Stack
            {
                double railW = 108;
                DrawSideNav(14, railW, 16);
                double mx = 14 + railW + 12;
                double mw = w - mx - 14;
                DrawSurface(new Rect(mx, 12, mw, 84), 16, isGlassChrome: false);
                DrawText("WI-FI RECEIVER", mx + 12, 20, 8.5, bMut, bold: true);
                dc.DrawRoundedRectangle(bAcc, null, new Rect(mx + mw - 58, 18, 46, 18), 9, 9);
                DrawText("LIVE", mx + mw - 46, 21, 8.5, bOnAcc, bold: true);
                dc.DrawRoundedRectangle(bSurf2, null, new Rect(mx + 12, 48, 114, 34), 8, 8);
                DrawText("482 917", mx + 26, 55, 14, bAcc, bold: true);

                DrawSurface(new Rect(mx, 104, mw, h - 116), 16, isGlassChrome: true);
                DrawText("MEDIA & MIXER SYNC", mx + 12, 112, 8.5, bSec, bold: true);
                DrawMiniPacman(dc, mx + 12, 134, mw - 24, acc, txt);
                break;
            }
        }

        dc.Pop();
        dc.DrawRoundedRectangle(null, new Pen(new SolidColorBrush(Color.FromArgb(120, acc.R, acc.G, acc.B)), 1.4), new Rect(0.7, 0.7, w - 1.4, h - 1.4), 14, 14);
    }

    private static void DrawMiniPacman(DrawingContext dc, double x, double y, double w, Color acc, Color txt)
    {
        dc.DrawRoundedRectangle(new SolidColorBrush(Color.FromArgb(55, 0, 0, 0)), null, new Rect(x, y, w, 14), 7, 7);
        double px = x + w * 0.44;
        dc.DrawLine(new Pen(new SolidColorBrush(Color.FromArgb(180, acc.R, acc.G, acc.B)), 2.2), new Point(x + 6, y + 7), new Point(px - 6, y + 7));
        var dotB = new SolidColorBrush(Color.FromArgb(200, txt.R, txt.G, txt.B));
        for (double dx = px + 12; dx < x + w - 8; dx += 11)
        {
            dc.DrawEllipse(dotB, null, new Point(dx, y + 7), 1.8, 1.8);
        }
        var pacGeo = new StreamGeometry();
        using (var ctx = pacGeo.Open())
        {
            double r = 6;
            double a1 = 28 * Math.PI / 180.0;
            double a2 = -28 * Math.PI / 180.0;
            ctx.BeginFigure(new Point(px, y + 7), true, true);
            ctx.LineTo(new Point(px + r * Math.Cos(a1), y + 7 + r * Math.Sin(a1)), true, false);
            ctx.ArcTo(new Point(px + r * Math.Cos(a2), y + 7 + r * Math.Sin(a2)), new Size(r, r), 0, true, SweepDirection.Clockwise, true, false);
        }
        pacGeo.Freeze();
        dc.DrawGeometry(new SolidColorBrush(Color.FromRgb(255, 216, 61)), null, pacGeo);
    }
}
