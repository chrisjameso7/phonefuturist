using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Windows.Foundation;

namespace PFLabs.Controls;

/// <summary>A line graph over a flat fill. New points come in from the right, like Task Manager.</summary>
public sealed partial class Graph : UserControl
{
    IReadOnlyList<double> values = [];
    double top = 100;
    int slots;

    public Graph() => InitializeComponent();

    /// <summary>Light lines at each quarter, for the bigger graphs.</summary>
    public bool Ruled { get; set; }

    /// <param name="numbers">Oldest first. Negative numbers are gaps and are left out.</param>
    /// <param name="max">The value at the top edge.</param>
    /// <param name="room">How many points fit across; the graph fills from the right until then. 0 stretches the points across.</param>
    public void Show(IReadOnlyList<double> numbers, double max, int room, string description)
    {
        (values, top, slots) = (numbers, Math.Max(max, 0.0001), room);
        AutomationProperties.SetName(this, description);
        Draw();
    }

    void OnSize(object sender, SizeChangedEventArgs e)
    {
        Area.Clip = new RectangleGeometry { Rect = new Rect(0, 0, e.NewSize.Width, e.NewSize.Height) };
        Draw();
    }

    void Draw()
    {
        double w = Area.ActualWidth, h = Area.ActualHeight;
        if (w < 2 || h < 2) return;

        if (Ruled)
        {
            var rules = new GeometryGroup();
            for (var i = 1; i < 4; i++) rules.Children.Add(new LineGeometry { StartPoint = new(0, Math.Round(h * i / 4)), EndPoint = new(w, Math.Round(h * i / 4)) });
            for (var i = 1; i < 6; i++) rules.Children.Add(new LineGeometry { StartPoint = new(Math.Round(w * i / 6), 0), EndPoint = new(Math.Round(w * i / 6), h) });
            Lines.Data = rules;
        }

        var count = Math.Max(slots, values.Count);
        var line = new PointCollection();
        for (var i = 0; i < values.Count; i++)
        {
            if (values[i] < 0) continue;
            var x = count < 2 ? w : w * (count - values.Count + i) / (count - 1);
            // Kept a pixel inside, so a line at 0 or at the top is still visible.
            line.Add(new Point(x, 1 + (h - 2) * (1 - Math.Clamp(values[i] / top, 0, 1))));
        }
        var under = new PointCollection();
        if (line.Count > 1)
        {
            under.Add(new Point(line[0].X, h));
            foreach (var p in line) under.Add(p);
            under.Add(new Point(line[^1].X, h));
        }
        else line.Clear();
        Line.Points = line;
        Under.Points = under;
    }
}
