using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;

namespace AudioHub.Controls;

/// <summary>
/// A row of retro LED segments that shows an audio level: green, then amber, then red.
/// Event-driven: the animation timer only runs while the meter is actively moving, so idle CPU is 0%.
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
    private int _lastLit = -1;

    public LedMeter()
    {
        Height = 18;
        _timer = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(50) };
        _timer.Tick += (_, _) => Step();
        Unloaded += (_, _) => _timer.Stop();
        IsVisibleChanged += (_, _) =>
        {
            if (!IsVisible) _timer.Stop();
            else if (_shown > 0 || _target > 0) _timer.Start();
        };
    }

    /// <summary>Sets the peak level (0 to 1). Starts animation only when visible and non-zero.</summary>
    public void SetLevel(double raw)
    {
        _target = Math.Sqrt(Math.Clamp(raw, 0.0, 1.0));
        if (!IsVisible)
        {
            _shown = _target;
            return;
        }
        if (_target > 0.001 || _shown > 0.001)
        {
            if (!_timer.IsEnabled) _timer.Start();
        }
    }

    /// <summary>Switches every segment off at once and stops the timer.</summary>
    public void Reset()
    {
        _timer.Stop();
        _target = 0;
        _shown = 0;
        if (_lastLit != 0)
        {
            _lastLit = 0;
            InvalidateVisual();
        }
    }

    private void Step()
    {
        if (!IsVisible)
        {
            _timer.Stop();
            return;
        }

        double next = _target > _shown ? _target : Math.Max(_target, _shown - 0.075);
        if (Math.Abs(next - _shown) < 0.001)
        {
            _shown = _target;
            if (_shown <= 0.001)
            {
                _shown = 0;
                _timer.Stop();
            }
            else
            {
                // Reached target and steady; stop until a new level arrives.
                _timer.Stop();
            }
        }
        else
        {
            _shown = next;
        }

        int lit = (int)(_shown * Segments + 0.5);
        if (lit != _lastLit)
        {
            _lastLit = lit;
            InvalidateVisual();
        }
    }

    protected override void OnRender(DrawingContext dc)
    {
        const double gap = 3;
        double width = (ActualWidth - gap * (Segments - 1)) / Segments;
        if (width < 1) width = 1;
        int lit = (int)(_shown * Segments + 0.5);
        _lastLit = lit;

        var res = Application.Current?.Resources;
        Brush low = res?["GreenBrush"] as Brush ?? Green;
        Brush mid = res?["AmberBrush"] as Brush ?? Amber;
        Brush high = res?["RedBrush"] as Brush ?? Red;
        Brush off = res?["LedOffBrush"] as Brush ?? Off;

        for (int i = 0; i < Segments; i++)
        {
            Brush brush = i >= lit ? off : i < 12 ? low : i < 17 ? mid : high;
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
