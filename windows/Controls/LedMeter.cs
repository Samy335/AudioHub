using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;

namespace AudioHub.Controls;

/// <summary>
/// A row of retro LED segments that shows an audio level: green, then amber, then red.
/// Like the meter in the phone app, it jumps up quickly and falls back smoothly.
/// </summary>
public sealed class LedMeter : FrameworkElement
{
    private const int Segments = 20;

    private static readonly Brush Green = Make("#3DFF7F");
    private static readonly Brush Amber = Make("#FFB000");
    private static readonly Brush Red = Make("#FF4D4D");
    private static readonly Brush Off = Make("#12301D");

    private readonly DispatcherTimer _timer;
    private double _target;
    private double _shown;

    public LedMeter()
    {
        Height = 18;
        _timer = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(40) };
        _timer.Tick += (_, _) => Step();
        Loaded += (_, _) => _timer.Start();
        Unloaded += (_, _) => _timer.Stop();
    }

    /// <summary>Sets the peak level (0 to 1). Call it as often as new levels arrive.</summary>
    public void SetLevel(double raw)
    {
        _target = Math.Sqrt(Math.Clamp(raw, 0.0, 1.0)); // square root so quiet sounds still show
    }

    /// <summary>Switches every segment off at once.</summary>
    public void Reset()
    {
        _target = 0;
        _shown = 0;
        InvalidateVisual();
    }

    private void Step()
    {
        double next = _target > _shown ? _target : Math.Max(_target, _shown - 0.06);
        if (Math.Abs(next - _shown) < 0.0005) return;
        _shown = next;
        InvalidateVisual();
    }

    protected override void OnRender(DrawingContext dc)
    {
        const double gap = 3;
        double width = (ActualWidth - gap * (Segments - 1)) / Segments;
        if (width < 1) width = 1;
        int lit = (int)(_shown * Segments + 0.5);

        for (int i = 0; i < Segments; i++)
        {
            Brush brush = i >= lit ? Off : i < 12 ? Green : i < 17 ? Amber : Red;
            dc.DrawRectangle(brush, null, new Rect(i * (width + gap), 0, width, ActualHeight));
        }
    }

    private static Brush Make(string hex)
    {
        var brush = new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex));
        brush.Freeze();
        return brush;
    }
}
