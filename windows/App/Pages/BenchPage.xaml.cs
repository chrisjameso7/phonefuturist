using System.Globalization;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Navigation;
using PFLabs.Core;
using PFLabs.Services;
using Windows.UI.Text;

namespace PFLabs.Pages;

public sealed class CheckRow
{
    public required string Name { get; init; }
    public required string Now { get; init; }
    public bool Ok { get; init; }
    public Visibility Good => Ok ? Visibility.Visible : Visibility.Collapsed;
    public Visibility Bad => Ok ? Visibility.Collapsed : Visibility.Visible;
}

public sealed class StageRow
{
    public required string Name { get; init; }
    public bool IsDone { get; init; }
    public bool IsNow { get; init; }
    public Thickness Edge { get; init; }
    public Visibility Done => IsDone ? Visibility.Visible : Visibility.Collapsed;
    public Visibility Now => IsNow ? Visibility.Visible : Visibility.Collapsed;
    public FontWeight Weight => IsNow ? FontWeights.SemiBold : FontWeights.Normal;
    public double Strength => IsDone || IsNow ? 1 : 0.6;
}

public sealed class DetailRow
{
    public required string Name { get; init; }
    public required string Value { get; init; }
}

public sealed class WorkloadRow
{
    public required string Name { get; init; }
    public required string Detail { get; init; }
    public required string Score { get; init; }
    public required string Time { get; init; }
    public string Change { get; init; } = "";
    public double Percent { get; init; }
    public bool Faster => Percent >= 0;
    public Visibility HasChange => Change.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
    // The bar starts from the middle; 15% either way fills it.
    double Reach => Math.Min(Math.Abs(Percent) / 15, 1) / 2;
    public double From => Faster ? 0.5 : 0.5 - Reach;
    public double To => Faster ? 0.5 + Reach : 0.5;
    public string Text => $"{Name}\t{Score}\t{Time}\t{Change}".TrimEnd();
}

public sealed class RealRow
{
    public required string Name { get; init; }
    public string Detail { get; init; } = "";
    public string Time { get; init; } = "";
    // Not "Single": the markup compiler reads that as a number type and stops with an empty error.
    public required string OneCore { get; init; }
    public required string EveryCore { get; init; }
    public bool Total { get; init; }
    public FontWeight Weight => Total ? FontWeights.SemiBold : FontWeights.Normal;
}

public sealed partial class BenchPage : Page
{
    static readonly (Stage Stage, string Name, string Doing)[] StageNames =
    [
        (Stage.SingleCore, "Single-core", "Testing one core at a time"),
        (Stage.MultiCore, "Multi-core", "Testing every core at once"),
        (Stage.Graphics, "Graphics", "Testing the graphics processor"),
        (Stage.Memory, "Memory", "Testing memory speed"),
        (Stage.Storage, "Storage", "Testing the drive"),
        (Stage.RealWork, "Real work", "Physics, text, search and navigation"),
    ];

    BenchRun? shown;
    double place;

    public BenchPage()
    {
        InitializeComponent();
        Loaded += (_, _) =>
        {
            App.Session.Changed += OnSession;
            App.Monitor.Changed += OnReading;
            App.Store.Changed += OnStore;
        };
        Unloaded += (_, _) =>
        {
            App.Session.Changed -= OnSession;
            App.Monitor.Changed -= OnReading;
            App.Store.Changed -= OnStore;
        };
    }

    protected override void OnNavigatedTo(NavigationEventArgs e)
    {
        if (e.Parameter is Guid id) Show(id);
        else if (App.Session.Active == Kind.Bench) ShowRunning();
        else if (App.Session.Failure?.Kind != Kind.Bench && App.Store.Latest is { } latest) Show(latest.Id);
        else ShowReady();
    }

    void Only(UIElement which)
    {
        foreach (var x in new UIElement[] { Ready, Running, Result }) x.Visibility = x == which ? Visibility.Visible : Visibility.Collapsed;
    }

    // ---- Ready

    void ShowReady()
    {
        shown = null;
        var failure = App.Session.Failure is { Kind: Kind.Bench } f ? f.Why : null;
        FailureBar.IsOpen = failure is not null;
        FailureBar.Message = failure ?? "";
        ReadyRun.IsEnabled = !App.Session.Busy;
        ShowChecks();
        Only(Ready);
    }

    void ShowChecks()
    {
        var c = ThisPc.Conditions(App.Monitor.RecentLoad);
        var rows = new List<CheckRow>();
        if (c.PluggedIn is { } plugged) rows.Add(new() { Name = "Plugged in", Now = plugged ? "Yes" : "On battery", Ok = plugged });
        rows.Add(new() { Name = "Battery saver", Now = c.BatterySaver ? "On" : "Off", Ok = !c.BatterySaver });
        rows.Add(new() { Name = "Other apps", Now = c.OtherAppsPercent is { } o ? $"Using {o:0}% of the processor" : "Checking", Ok = !(c.OtherAppsPercent > RunRules.MaxOtherApps) });
        if (c.PowerMode is { } mode) rows.Add(new() { Name = "Power mode", Now = mode, Ok = mode != "Best power efficiency" });
        Checks.ItemsSource = rows;
    }

    // ---- Running

    public void ShowRunning()
    {
        if (App.Session.Active != Kind.Bench) return;
        shown = null;
        Only(Running);
        OnSession();
        OnReading();
    }

    Stage? listed;

    void OnSession()
    {
        var s = App.Session;
        AgainButton.IsEnabled = ReadyRun.IsEnabled = !s.Busy;
        if (s.Active != Kind.Bench)
        {
            // Stopped or failed: Finished shows the result when there is one.
            if (Running.Visibility == Visibility.Visible)
            {
                if (s.Failure?.Kind != Kind.Bench && App.Store.Latest is { } latest) Show(latest.Id); else ShowReady();
            }
            return;
        }
        if (Running.Visibility != Visibility.Visible) return;
        Percent.Text = $"{Math.Round(s.Overall * 100)}%";
        Overall.To = s.Overall;
        StopButton.IsEnabled = !s.Stopping;
        StopText.Text = s.Stopping ? "Stopping" : "Stop test";
        var stage = StageNames[(int)s.Stage];
        StageText.Text = s.Stopping ? "Finishing this step, then stopping" : stage.Doing;
        if (listed == s.Stage && s.Overall > 0) return;
        listed = s.Stage;
        Stages.ItemsSource = StageNames.Select((x, i) => new StageRow { Name = x.Name, IsDone = i < (int)s.Stage, IsNow = i == (int)s.Stage, Edge = new Thickness(0, i == 0 ? 0 : 1, 0, 0) }).ToList();
    }

    void OnReading()
    {
        if (Ready.Visibility == Visibility.Visible) { ShowChecks(); return; }
        if (Running.Visibility != Visibility.Visible || App.Monitor.Latest is not { } r) return;
        var speeds = App.Monitor.History.TakeLast(LiveMonitor.Minute).Select(x => x.CpuMhz).ToList();
        LiveSpeed.Text = r.CpuMhz > 0 ? $"{r.CpuMhz / 1000:0.0} GHz" : "Not available";
        LiveGraph.Show(speeds, Top(speeds), LiveMonitor.Minute, $"Processor speed over the last minute, now {LiveSpeed.Text}");
    }

    /// <summary>The next half GHz above the fastest reading.</summary>
    static double Top(IEnumerable<double> mhz) => Math.Ceiling((mhz.DefaultIfEmpty(0).Max() + 1) / 500) * 500;

    void OnStop(object sender, RoutedEventArgs e) => App.Session.Stop();
    void OnRun(object sender, RoutedEventArgs e) => App.Window.RunBench();

    // ---- Result

    public void Show(Guid id)
    {
        if (App.Store.Find(id) is not { } run) { ShowReady(); return; }
        shown = run;
        var before = App.Store.Before(run);
        ResultWhen.Text = Wording.When(run.At, DateTimeOffset.Now);
        Single.Text = Wording.Number(run.SingleCore);
        Multi.Text = Wording.Number(run.MultiCore);
        SingleChange.Text = Wording.SinceLast(run.SingleCore, before?.SingleCore);
        MultiChange.Text = Wording.SinceLast(run.MultiCore, before?.MultiCore);

        var all = App.Store.Runs.Select(r => r.SingleCore).ToList();
        int low = all.Min(), high = all.Max(), rank = all.Count(x => x > run.SingleCore) + 1;
        Placing.Text = all.Count == 1 ? "Your first run" : rank == 1 ? "Your fastest yet" : $"{Ordinal(rank)} fastest of {all.Count}";
        place = high > low ? (run.SingleCore - low) / (double)(high - low) : 0.5;
        Lowest.Text = all.Count == 1 ? "" : Wording.Number(low);
        Highest.Text = all.Count == 1 ? "" : Wording.Number(high);
        PlaceTheMark();

        Workloads.ItemsSource = BenchScoring.Workloads.Select((w, i) =>
        {
            var change = before is null ? null : Wording.ChangePercent(run.WorkloadScore(i), before.WorkloadScore(i));
            return new WorkloadRow { Name = w.Label, Detail = w.Detail, Score = Wording.Number(run.WorkloadScore(i)), Time = $"{run.WorkloadMs[i].ToString("0.0", CultureInfo.CurrentCulture)} ms", Percent = change ?? 0, Change = change is { } p ? Wording.Signed(p) : "" };
        }).ToList();

        RealCard.Visibility = run.Real.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
        Real.ItemsSource = run.Real.Count == 0 ? null : run.Real.Select(r =>
        {
            var w = BenchScoring.RealWork.First(x => x.Id == r.Id);
            return new RealRow { Name = w.Label, Detail = w.Detail, Time = $"{r.Ms.ToString("0", CultureInfo.CurrentCulture)} ms", OneCore = Wording.Number(r.Single), EveryCore = Wording.Number(r.Multi) };
        }).Append(new RealRow { Name = "All four", OneCore = Wording.Number(run.RealSingle), EveryCore = Wording.Number(run.RealMulti), Total = true }).ToList();

        var clocks = run.ClockMhz;
        ClockCard.Visibility = clocks.Count > 4 ? Visibility.Visible : Visibility.Collapsed;
        if (clocks.Count > 4)
        {
            ClockAverage.Text = $"{clocks.Average() / 1000:0.0} GHz on average";
            ClockGraph.Show(clocks, Top(clocks), 0, $"Processor speed during the run, {ClockAverage.Text}");
        }

        var c = run.Conditions;
        Details.ItemsSource = Rows(
            ("Power", c.PluggedIn switch { true => "Plugged in", false => "On battery", null => "No battery" }),
            ("Power mode", c.BatterySaver ? "Battery saver" : c.PowerMode),
            ("Other apps", c.OtherAppsPercent is { } o ? $"{o:0}% of processor" : null),
            ("Length", Wording.Duration(run.DurationS)),
            ("Threads", run.Threads.ToString(CultureInfo.CurrentCulture)),
            ("Version", run.Version.Replace("pf-bench-native-", "PF Bench ")));
        Parts.ItemsSource = Rows(
            ("Graphics", run.Graphics is { } g ? Wording.Number(g) : run.GraphicsSkipped ?? "Skipped"),
            ("Graphics chip", run.GraphicsName),
            ("Memory", Wording.Number(run.Memory)),
            ("Memory speed", $"{run.MemoryGbps:0.0} GB/s"),
            ("Memory delay", $"{run.LatencyNs:0} ns"),
            ("Storage", run.Storage is { } s ? Wording.Number(s) : run.StorageSkipped ?? "Skipped"),
            ("Drive reads", run.StorageReadMbps is { } read ? Wording.Bytes(read * 1_048_576) : null),
            ("Drive writes", run.StorageWriteMbps is { } write ? Wording.Bytes(write * 1_048_576) : null));

        CountsYes.Visibility = run.Counts ? Visibility.Visible : Visibility.Collapsed;
        CountsNo.Visibility = run.Counts ? Visibility.Collapsed : Visibility.Visible;
        CountsText.Text = run.Counts ? "A clean run. Saved on this PC." : $"Saved, but it doesn't count: {string.Join(". ", run.Problems.Select((p, i) => i == 0 ? char.ToLower(p[0], CultureInfo.CurrentCulture) + p[1..] : p))}.";
        CopyText.Text = "Copy result";
        CopyIcon.Glyph = "\uE8C8";
        AgainButton.IsEnabled = !App.Session.Busy;
        Only(Result);
    }

    static List<DetailRow> Rows(params (string Name, string? Value)[] rows) => [.. rows.Where(r => !string.IsNullOrEmpty(r.Value)).Select(r => new DetailRow { Name = r.Name, Value = r.Value! })];

    static string Ordinal(int n) => (n % 100) is 11 or 12 or 13 ? $"{n}th" : (n % 10) switch { 1 => $"{n}st", 2 => $"{n}nd", 3 => $"{n}rd", _ => $"{n}th" };

    void PlaceTheMark() => PlaceMark.Margin = new Thickness(place * Math.Max(0, PlaceTrack.ActualWidth - 3), 0, 0, 0);
    void OnPlaceSize(object sender, SizeChangedEventArgs e) => PlaceTheMark();

    void OnStore()
    {
        if (shown is not null && App.Store.Find(shown.Id) is null)
        {
            if (App.Store.Latest is { } latest) Show(latest.Id); else ShowReady();
        }
    }

    bool below;

    void OnSize(object sender, SizeChangedEventArgs e)
    {
        var narrow = e.NewSize.Width < 900;
        if (narrow == below) return;
        below = narrow;
        DetailScroll.Content = null;
        DetailsBelow.Content = null;
        DetailList.Padding = narrow ? new Thickness(0) : new Thickness(20, 24, 20, 24);
        if (narrow) DetailsBelow.Content = DetailList; else DetailScroll.Content = DetailList;
        DetailColumn.Width = new GridLength(narrow ? 0 : 288);
    }

    void OnCopy(object sender, RoutedEventArgs e)
    {
        if (shown is null) return;
        Sharing.Copy(shown);
        CopyText.Text = "Copied";
        CopyIcon.Glyph = "\uE73E";
    }

    void OnCopyRow(object sender, RoutedEventArgs e) => Sharing.Copy((string)((FrameworkElement)sender).Tag);
    async void OnExport(object sender, RoutedEventArgs e) { if (shown is not null) await Sharing.Export([shown]); }
    async void OnDelete(object sender, RoutedEventArgs e) { if (shown is not null) await Dialogs.Delete(XamlRoot, ActualTheme, shown); }
}
