using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Navigation;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs.Pages;

public sealed partial class ThrottlePage : Page
{
    ThrottleRun? shown;
    bool live;

    public ThrottlePage()
    {
        InitializeComponent();
        Loaded += (_, _) => App.Session.Changed += OnSession;
        Unloaded += (_, _) => App.Session.Changed -= OnSession;
    }

    protected override void OnNavigatedTo(NavigationEventArgs e)
    {
        if (e.Parameter is Guid id) Show(App.Store.Throttles.FirstOrDefault(t => t.Id == id));
        else if (App.Session.Active == Kind.Throttle) OnSession();
        else Show(App.Store.Throttles.FirstOrDefault());
    }

    static Visibility On(bool yes) => yes ? Visibility.Visible : Visibility.Collapsed;

    void Layout(bool running, bool numbers, bool speed)
    {
        live = running;
        StartBar.Visibility = On(!running);
        StopButton.Visibility = On(running);
        Numbers.Visibility = GraphCard.Visibility = On(numbers);
        SpeedCard.Visibility = On(speed);
        Empty.Visibility = On(!numbers && !running);
        DeleteButton.Visibility = On(!running && numbers);
        StartButton.IsEnabled = !App.Session.Busy;
    }

    void Show(ThrottleRun? run)
    {
        shown = run;
        var failure = App.Session.Failure is { Kind: Kind.Throttle } f ? f.Why : null;
        (FailureBar.IsOpen, FailureBar.Message) = (failure is not null, failure ?? "");
        Layout(false, run is not null, run?.Samples.Any(s => s.Mhz is not null) == true);
        if (run is null)
        {
            Heading.Text = "Throttle test";
            About.Text = "How much speed this PC loses as it heats up";
            return;
        }
        Heading.Text = $"Throttle test, {Wording.When(run.At, DateTimeOffset.Now)}";
        About.Text = $"{Wording.Duration(run.Samples[^1].Second)} at full load, {run.PluggedIn switch { true => "plugged in", false => "on battery", null => "no battery" }}";
        Numbers.Show(
            ("Speed kept", $"{run.Kept * 100:0}%", run.Kept >= 0.9 ? "Barely slowed down" : run.Kept >= 0.7 ? "Some slowing, normal for a laptop" : "Slowed down a lot"),
            ("Slowed down after", run.SlowedAt is { } s ? $"{s / 60}:{s % 60:00}" : "Never", run.SlowedAt is null ? "Stayed above 90%" : "Fell below 90% of its best"),
            ("At the end", $"{run.AtEnd * 100:0}%", "of its best speed"),
            ("After two minutes' rest", run.Recovered is { } r ? $"{Math.Min(r, 1) * 100:0}%" : "–", run.Recovered is null ? "Stopped before this part" : "of its best speed came back"));
        Draw(run.Samples, run.Samples.Count);
        MiddleNote.Text = run.SlowedAt is { } at ? $"Slowed down at {at / 60}:{at % 60:00}" : "Held its speed";
        EndNote.Text = Wording.Duration(run.Samples[^1].Second);
    }

    void Draw(IReadOnlyList<ThrottleSample> samples, int room)
    {
        if (samples.Count == 0) return;
        var peak = samples.Max(s => s.Rate);
        GraphNote.Text = "100% at the top";
        RateGraph.Show([.. samples.Select(s => s.Rate / peak * 100)], 105, room, $"Work done over the test, now at {samples[^1].Rate / peak * 100:0} percent of its best");
        var speeds = samples.Select(s => s.Mhz ?? -1).ToList();
        SpeedNote.Text = $"{speeds.Max() / 1000:0.0} GHz at first, {speeds[^1] / 1000:0.0} GHz at the end";
        SpeedGraph.Show(speeds, Math.Ceiling((speeds.Max() + 1) / 500) * 500, room, $"Processor speed over the test, {SpeedNote.Text}");
    }

    void OnSession()
    {
        var s = App.Session;
        if (s.Active != Kind.Throttle)
        {
            StartButton.IsEnabled = !s.Busy;
            if (live) Show(App.Store.Throttles.FirstOrDefault());
            return;
        }
        shown = null;
        var samples = s.ThrottleSamples;
        Layout(true, samples.Count > 0, samples.Any(x => x.Mhz is not null));
        FailureBar.IsOpen = false;
        Heading.Text = "Throttle test is running";
        var total = s.ThrottleMinutes * 60;
        var done = samples.Count * 10;
        About.Text = s.Stopping ? "Finishing these ten seconds, then stopping" : s.RestLeft is { } rest ? $"Resting, {Wording.Duration(rest)} left, then one last burst" : samples.Count == 0 ? "Measuring the first ten seconds" : $"{Wording.Duration(done)} of {Wording.Duration(total)}";
        StopButton.IsEnabled = !s.Stopping;
        StopText.Text = samples.Count >= 3 ? "Stop and keep the result" : "Stop test";
        if (samples.Count == 0) return;
        var peak = samples.Max(x => x.Rate);
        var now = samples[^1];
        var slow = samples.FirstOrDefault(x => x.Rate < 0.9 * peak)?.Second;
        Numbers.Show(
            ("Right now", $"{now.Rate / peak * 100:0}%", "of its best speed"),
            ("Processor", now.Mhz is { } mhz ? $"{mhz / 1000:0.0}" : "–", "GHz on average"),
            ("Slowed down after", slow is { } at ? $"{at / 60}:{at % 60:00}" : "Not yet", slow is null ? "Still above 90%" : "Fell below 90% of its best"));
        Draw(samples, s.ThrottleMinutes * 6);
        MiddleNote.Text = "";
        EndNote.Text = $"{s.ThrottleMinutes} minutes";
    }

    void OnStart(object sender, RoutedEventArgs e) => App.Session.StartThrottle(int.Parse((string)((ComboBoxItem)Length.SelectedItem).Tag));
    void OnStop(object sender, RoutedEventArgs e) => App.Session.Stop();
    async void OnDelete(object sender, RoutedEventArgs e) { if (shown is not null && await Dialogs.Delete(XamlRoot, ActualTheme, shown)) Show(App.Store.Throttles.FirstOrDefault()); }
}
