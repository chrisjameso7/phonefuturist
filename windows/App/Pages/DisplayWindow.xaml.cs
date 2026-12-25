using Microsoft.UI;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Windows.System;
using Windows.UI;

namespace PFLabs.Pages;

/// <summary>Full-screen pictures for checking a screen by eye. The same set as the phone app.</summary>
public sealed partial class DisplayWindow : Window
{
    public static readonly (string Name, string Hint)[] Pictures =
    [
        ("Black", "Bright dots are stuck pixels. Light at the edges is backlight bleed."),
        ("White", "Dark dots are dead pixels. Look for tinted patches too."),
        ("Red", "A dot that isn't red is a stuck or dead part of a pixel."),
        ("Green", "A dot that isn't green is a stuck or dead part of a pixel."),
        ("Blue", "A dot that isn't blue is a stuck or dead part of a pixel."),
        ("Middle grey", "Darker corners, blotches or a colour tint mean an uneven screen."),
        ("Dark grey", "OLED screens can look grainy or striped here."),
        ("Near black", "Count the squares you can tell from black. Seeing number 1 or 2 is excellent."),
        ("Smooth blends", "Each bar should fade evenly, without visible steps."),
        ("Motion", "Watch the edge of the moving bar. Smearing or trails mean slow pixels."),
    ];

    readonly TaskCompletionSource<bool> done = new();
    readonly DispatcherTimer hide = new() { Interval = TimeSpan.FromSeconds(3.5) };
    int at = -1;
    Action? stopMotion;

    DisplayWindow()
    {
        InitializeComponent();
        AppWindow.SetPresenter(AppWindowPresenterKind.FullScreen);
        hide.Tick += (_, _) => { hide.Stop(); Hint.Visibility = Visibility.Collapsed; };
        Closed += (_, _) => { stopMotion?.Invoke(); hide.Stop(); done.TrySetResult(false); };
        Root.Loaded += (_, _) => { Keys.Focus(FocusState.Programmatic); Show(0); };
    }

    /// <summary>True when every picture was seen.</summary>
    public static async Task<bool> Run(nint beside)
    {
        var window = new DisplayWindow();
        // On the screen the app is on, which is the one being tested.
        var area = DisplayArea.GetFromWindowId(Win32Interop.GetWindowIdFromWindow(beside), DisplayAreaFallback.Nearest).OuterBounds;
        window.AppWindow.MoveAndResize(area);
        window.Activate();
        return await window.done.Task;
    }

    void Show(int next)
    {
        if (next < 0) return;
        if (next >= Pictures.Length) { done.TrySetResult(true); Close(); return; }
        at = next;
        stopMotion?.Invoke();
        stopMotion = null;
        Picture.Children.Clear();
        Picture.RowDefinitions.Clear();
        Picture.ColumnDefinitions.Clear();
        static SolidColorBrush Brush(byte r, byte g, byte b) => new(Color.FromArgb(255, r, g, b));
        Picture.Background = Pictures[at].Name switch
        {
            "White" => Brush(255, 255, 255), "Red" => Brush(255, 0, 0), "Green" => Brush(0, 255, 0), "Blue" => Brush(0, 0, 255),
            "Middle grey" => Brush(128, 128, 128), "Dark grey" => Brush(26, 26, 26), "Motion" => Brush(32, 32, 32), _ => Brush(0, 0, 0),
        };
        if (Pictures[at].Name == "Near black") NearBlack(Brush);
        if (Pictures[at].Name == "Smooth blends") Blends();
        if (Pictures[at].Name == "Motion") Motion();
        Heading.Text = $"{at + 1} of {Pictures.Length}: {Pictures[at].Name}";
        Text.Text = Pictures[at].Hint;
        Hint.Visibility = Visibility.Visible;
        hide.Stop();
        hide.Start();
    }

    void NearBlack(Func<byte, byte, byte, SolidColorBrush> brush)
    {
        for (var i = 0; i < 4; i++) { Picture.RowDefinitions.Add(new()); Picture.ColumnDefinitions.Add(new()); }
        for (byte v = 0; v < 16; v++)
        {
            var square = new Border { Margin = new Thickness(24), Background = brush(v, v, v), Child = new TextBlock { Text = $"{v}", Foreground = brush(58, 58, 58), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center } };
            Grid.SetRow(square, v / 4);
            Grid.SetColumn(square, v % 4);
            Picture.Children.Add(square);
        }
    }

    void Blends()
    {
        Color[] ends = [Color.FromArgb(255, 255, 255, 255), Color.FromArgb(255, 255, 0, 0), Color.FromArgb(255, 0, 255, 0), Color.FromArgb(255, 0, 0, 255)];
        for (var i = 0; i < ends.Length; i++)
        {
            Picture.RowDefinitions.Add(new());
            // The one place a gradient belongs in this app: it's what is being tested.
            var bar = new Border { Background = new LinearGradientBrush(new GradientStopCollection { new() { Color = Color.FromArgb(255, 0, 0, 0), Offset = 0 }, new() { Color = ends[i], Offset = 1 } }, 0) };
            Grid.SetRow(bar, i);
            Picture.Children.Add(bar);
        }
    }

    void Motion()
    {
        var move = new TranslateTransform();
        var bar = new Border { Background = new SolidColorBrush(Colors.White), HorizontalAlignment = HorizontalAlignment.Left, RenderTransform = move };
        var count = new TextBlock { Foreground = new SolidColorBrush(Color.FromArgb(255, 163, 163, 170)), HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(24) };
        Picture.Children.Add(bar);
        Picture.Children.Add(count);
        var clock = System.Diagnostics.Stopwatch.StartNew();
        double from = 0;
        var frames = 0;
        void Frame(object? sender, object e)
        {
            double w = Picture.ActualWidth, wide = w * 0.12, now = clock.Elapsed.TotalSeconds;
            bar.Width = wide;
            move.X = now * 0.5 % 1 * (w + wide) - wide;
            frames++;
            if (now - from < 1) return;
            count.Text = $"{frames / (now - from):0} frames a second";
            (from, frames) = (now, 0);
        }
        CompositionTarget.Rendering += Frame;
        stopMotion = () => CompositionTarget.Rendering -= Frame;
    }

    void OnClick(object sender, PointerRoutedEventArgs e) { Show(at + 1); Keys.Focus(FocusState.Programmatic); }
    void OnNext(object sender, RoutedEventArgs e) => Show(at + 1);

    void OnKey(object sender, KeyRoutedEventArgs e)
    {
        switch (e.Key)
        {
            case VirtualKey.Escape: Close(); break;
            case VirtualKey.Left: Show(at - 1); break;
            case VirtualKey.Right: Show(at + 1); break;
            default: return;  // Space and Enter press the button by themselves
        }
        e.Handled = true;
    }
}
