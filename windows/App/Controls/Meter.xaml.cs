using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;

namespace PFLabs.Controls;

/// <summary>A flat bar from <see cref="From"/> to <see cref="To"/>, both 0 to 1. Blue when it's the one that matters.</summary>
public sealed partial class Meter : UserControl
{
    public static readonly DependencyProperty FromProperty = Register(nameof(From), 0.0);
    public static readonly DependencyProperty ToProperty = Register(nameof(To), 0.0);
    public static readonly DependencyProperty AccentProperty = Register(nameof(Accent), true);

    static DependencyProperty Register<T>(string name, T start) => DependencyProperty.Register(name, typeof(T), typeof(Meter), new PropertyMetadata(start, (d, _) => ((Meter)d).Draw()));

    public Meter() => InitializeComponent();

    public double From { get => (double)GetValue(FromProperty); set => SetValue(FromProperty, value); }
    public double To { get => (double)GetValue(ToProperty); set => SetValue(ToProperty, value); }
    public bool Accent { get => (bool)GetValue(AccentProperty); set => SetValue(AccentProperty, value); }

    void OnSize(object sender, SizeChangedEventArgs e) => Draw();

    void Draw()
    {
        double w = Area.ActualWidth, a = Math.Clamp(From, 0, 1), b = Math.Clamp(To, 0, 1);
        foreach (var (bar, on) in new[] { (Loud, Accent), (Quiet, !Accent) })
        {
            bar.Visibility = on && b > a ? Visibility.Visible : Visibility.Collapsed;
            bar.Margin = new Thickness(a * w, 0, 0, 0);
            bar.Width = Math.Max(0, (b - a) * w);
        }
    }
}
