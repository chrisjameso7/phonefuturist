using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs.Pages;

public sealed partial class DisplayPage : Page
{
    public DisplayPage()
    {
        InitializeComponent();
        Steps.Show([.. DisplayWindow.Pictures.Select(p => (p.Name, (string?)p.Hint))]);
        Loaded += (_, _) => Show();
    }

    void Show()
    {
        var last = App.Store.Checks.FirstOrDefault(c => c.Kind == HandsOnCheck.Display);
        Last.Text = last is null ? "Finds dead pixels, uneven patches, weak contrast and smearing" : $"{Wording.When(last.At, DateTimeOffset.Now)}: {(last.Clean ? "no faults" : last.Detail.ToLowerInvariant())}";
        var s = ThisPc.Screen();
        Screen.Show(("Resolution", s is { } r ? $"{r.Width} × {r.Height}" : null), ("Refresh rate", s is { Hz: > 1 } h ? $"{h.Hz} Hz" : null), ("Scaling", $"{Math.Round(Native.Dpi(App.Window.Handle) / 0.96)}%"));
    }

    async void OnStart(object sender, RoutedEventArgs e)
    {
        var finished = await DisplayWindow.Run(App.Window.Handle);
        if (!finished) return;
        var clean = await Dialogs.Clean(XamlRoot, ActualTheme, "How did the screen look?", "Dead or stuck pixels, patches of a different shade, light leaking from the edges or trails behind the moving bar all count as faults.", "No faults", "I saw a fault");
        if (clean is null) return;
        App.Store.Add(new HandsOnCheck(Guid.NewGuid(), DateTimeOffset.Now, HandsOnCheck.Display, clean.Value, clean.Value ? "Checked by eye, full screen" : "Fault seen by eye"));
        Show();
    }
}
