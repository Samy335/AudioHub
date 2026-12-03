using System.Globalization;
using System.Windows;
using System.Windows.Media;
using AudioHub.Services;

namespace AudioHub.Controls;

/// <summary>
/// Live interactive vector preview of any staged Design + Color Palette + Liquid Glass mode
/// inside Settings before the user clicks Apply Design. Zero timers, redraws only on selection change.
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

        // Background + optional Liquid Glass ambient glow
        dc.DrawRectangle(new SolidColorBrush(bg), null, new Rect(0, 0, w, h));
        if (_glassMode != "matte" && !oled)
        {
            byte a1 = (byte)(_glassMode == "full" ? (t.IsLight ? 55 : 68) : (t.IsLight ? 35 : 40));
            var g1 = new RadialGradientBrush(Color.FromArgb(a1, acc.R, acc.G, acc.B), Color.FromArgb(0, acc.R, acc.G, acc.B));
            dc.DrawEllipse(g1, null, new Point(w * 0.25, h * 0.25), w * 0.35, h * 0.55);

            var g2 = new RadialGradientBrush(Color.FromArgb((byte)(a1 * 0.8), sec.R, sec.G, sec.B), Color.FromArgb(0, sec.R, sec.G, sec.B));
            dc.DrawEllipse(g2, null, new Point(w * 0.80, h * 0.78), w * 0.34, h * 0.55);
        }

        double rad = Math.Clamp(d.CardRadius * 0.65, 6, 12);
        var bTxt = new SolidColorBrush(txt);
        var bMut = new SolidColorBrush(mut);
        var bAcc = new SolidColorBrush(acc);
        var bSec = new SolidColorBrush(sec);
        var bOnAcc = new SolidColorBrush(onAcc);
        var bSurf2 = new SolidColorBrush(surf2);
        var dpi = VisualTreeHelper.GetDpi(this).PixelsPerDip;

        void DrawSurface(Rect r, double corner, bool isGlassChrome)
        {
            bool useGlass = _glassMode == "full" || (_glassMode == "accent" && isGlassChrome);
            Brush fill;
            Pen pen;
            if (useGlass)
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
                pen = new Pen(new SolidColorBrush(t.IsLight ? Color.FromArgb(38, 15, 23, 42) : Color.FromArgb(48, 255, 255, 255)), 1.0);
            }
            dc.DrawRoundedRectangle(fill, pen, r, corner, corner);
        }

        void DrawText(string text, double x, double y, double size, Brush brush, bool bold = false)
        {
            var ft = new FormattedText(
                text,
                CultureInfo.InvariantCulture,
                FlowDirection.LeftToRight,
                new Typeface(new FontFamily("Segoe UI"), FontStyles.Normal, bold ? FontWeights.Bold : FontWeights.Normal, FontStretches.Normal),
                size,
                brush,
                dpi);
            dc.DrawText(ft, new Point(x, y));
        }

        // Render miniature layout specific to the staged Design Preset!
        if (d.NavMode is "top-pill" or "console")
        {
            // Top Floating Glass Pill Bar
            var topR = new Rect(14, 12, w - 28, 30);
            DrawSurface(topR, 15, isGlassChrome: true);
            DrawText("Audio Hub", 26, 19, 11, bTxt, bold: true);
            string[] pills = { "Bluetooth", "Wi-Fi", "Settings" };
            double px = 112;
            for (int i = 0; i < pills.Length; i++)
            {
                if (i == 1)
                {
                    dc.DrawRoundedRectangle(bAcc, null, new Rect(px, 16, 56, 22), 11, 11);
                    DrawText(pills[i], px + 14, 20, 9.5, bOnAcc, bold: true);
                }
                else
                {
                    DrawText(pills[i], px + 8, 20, 9.5, bMut);
                }
                px += 68;
            }
            dc.DrawRoundedRectangle(new SolidColorBrush(Color.FromArgb(48, sec.R, sec.G, sec.B)), null, new Rect(w - 64, 17, 42, 20), 10, 10);
            DrawText("LIVE", w - 54, 21, 9, bSec, bold: true);

            if (d.Id == "pro-console")
            {
                // Pro Mixer Console: 5 Vertical DAW Channel Strips!
                int count = 5;
                double gap = 10;
                double stripW = (w - 28 - gap * (count - 1)) / count;
                string[] ch = { "MASTER", "PHONE", "CHROME", "SPOTIFY", "DISCORD" };
                double[] lvl = { 0.82, 0.66, 0.74, 0.52, 0.88 };
                for (int i = 0; i < count; i++)
                {
                    double sx = 14 + i * (stripW + gap);
                    var sr = new Rect(sx, 52, stripW, h - 64);
                    DrawSurface(sr, rad, isGlassChrome: false);
                    DrawText(ch[i], sx + 8, 59, 8, bMut, bold: true);
                    double trackH = sr.Height - 54;
                    double fx = sx + stripW * 0.34;
                    dc.DrawRoundedRectangle(bSurf2, null, new Rect(fx, 76, 6, trackH), 3, 3);
                    double fillH = trackH * lvl[i];
                    var chCol = i % 2 == 0 ? bAcc : bSec;
                    dc.DrawRoundedRectangle(chCol, null, new Rect(fx, 76 + trackH - fillH, 6, fillH), 3, 3);
                    DrawSurface(new Rect(fx - 7, 76 + trackH - fillH - 6, 20, 12), 4, isGlassChrome: true);
                    // Mini LEDs
                    for (int l = 0; l < 7; l++)
                    {
                        double ly = 76 + trackH - (l + 1) * (trackH / 7.5);
                        dc.DrawRoundedRectangle(l < (int)(lvl[i] * 7) ? chCol : bSurf2, null, new Rect(sx + stripW * 0.64, ly, 8, 5), 2, 2);
                    }
                    dc.DrawRoundedRectangle(new SolidColorBrush(Color.FromArgb(45, acc.R, acc.G, acc.B)), null, new Rect(sx + 8, sr.Bottom - 22, stripW - 16, 15), 5, 5);
                }
            }
            else
            {
                // Bento Command Deck / Neo-Cyber: 2-column Bento grid
                double colW = (w - 38) / 2;
                DrawSurface(new Rect(14, 52, colW, 74), rad, isGlassChrome: false);
                DrawText("WI-FI RECEIVER", 24, 60, 8.5, bAcc, bold: true);
                DrawText("482 917", 24, 78, 16, bTxt, bold: true);
                dc.DrawRoundedRectangle(bAcc, null, new Rect(14 + colW - 68, 84, 58, 22), 11, 11);
                DrawText("Active", 14 + colW - 54, 88, 9.5, bOnAcc, bold: true);

                DrawSurface(new Rect(24 + colW, 52, colW, 74), rad, isGlassChrome: true);
                DrawText("NOW PLAYING", 34 + colW, 60, 8.5, bSec, bold: true);
                DrawText("YouTube · Live", 34 + colW, 76, 10.5, bTxt, bold: true);
                DrawMiniPacman(dc, 34 + colW, 99, colW - 20, acc, txt);

                // Bottom wide meter strip
                DrawSurface(new Rect(14, 134, w - 28, h - 146), rad, isGlassChrome: false);
                DrawText("ACTIVE ROUTES", 24, 142, 8.5, bMut, bold: true);
                double barW = w - 135;
                dc.DrawRoundedRectangle(bSurf2, null, new Rect(106, 162, barW, 8), 4, 4);
                dc.DrawRoundedRectangle(bAcc, null, new Rect(106, 162, barW * 0.74, 8), 4, 4);
                DrawText("Master", 24, 158, 9.5, bTxt, bold: true);
            }
        }
        else
        {
            // Left Sidebar Rail / Zen Spatial Split Layout
            double railW = d.NavMode == "split" ? 132 : 108;
            var railR = new Rect(14, 12, railW, h - 24);
            DrawSurface(railR, d.Id == "liquid-studio" ? 16 : rad, isGlassChrome: true);
            DrawText("Audio Hub", 24, 22, 11.5, bTxt, bold: true);
            dc.DrawRoundedRectangle(new SolidColorBrush(Color.FromArgb(46, acc.R, acc.G, acc.B)), null, new Rect(22, 46, railW - 16, 24), 8, 8);
            dc.DrawRoundedRectangle(bAcc, null, new Rect(22, 51, 3, 14), 1.5, 1.5);
            DrawText("Wi-Fi Link", 32, 51, 9.5, bAcc, bold: true);
            DrawText("Bluetooth", 32, 79, 9.5, bMut);
            DrawText("Settings", 32, 103, 9.5, bMut);

            // Right workspace cards
            double mx = 14 + railW + 12;
            double mw = w - mx - 14;
            DrawSurface(new Rect(mx, 12, mw, 82), rad, isGlassChrome: _glassMode == "full");
            DrawText("WI-FI RECEIVER", mx + 12, 20, 8.5, bMut, bold: true);
            dc.DrawRoundedRectangle(bAcc, null, new Rect(mx + mw - 58, 18, 46, 18), 9, 9);
            DrawText("LIVE", mx + mw - 46, 21, 8.5, bOnAcc, bold: true);
            dc.DrawRoundedRectangle(bSurf2, null, new Rect(mx + 12, 46, 114, 34), 8, 8);
            DrawText("482 917", mx + 26, 53, 14, bAcc, bold: true);
            // Mini LEDs
            double lx = mx + 138;
            for (int k = 0; k < 10 && lx + 10 < mx + mw - 8; k++)
            {
                var lb = k < 7 ? bAcc : k < 9 ? bSec : bSurf2;
                dc.DrawRoundedRectangle(lb, null, new Rect(lx, 50, 7, 24), 2, 2);
                lx += 11;
            }

            // Bottom card with mini Pac-Man + slider
            DrawSurface(new Rect(mx, 102, mw, h - 114), rad, isGlassChrome: d.Id == "liquid-studio");
            DrawText("MEDIA & MIXER SYNC", mx + 12, 110, 8.5, bSec, bold: true);
            DrawMiniPacman(dc, mx + 12, 130, mw - 24, acc, txt);
            dc.DrawRoundedRectangle(bSurf2, null, new Rect(mx + 12, 158, mw - 24, 7), 3.5, 3.5);
            dc.DrawRoundedRectangle(bAcc, null, new Rect(mx + 12, 158, (mw - 24) * 0.68, 7), 3.5, 3.5);
            dc.DrawEllipse(bTxt, null, new Point(mx + 12 + (mw - 24) * 0.68, 161.5), 5.5, 5.5);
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
        // Classic golden Pac-Man wedge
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
