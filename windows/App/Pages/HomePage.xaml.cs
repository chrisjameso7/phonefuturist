using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs.Pages;

public sealed class RunRow
{
    public required Guid Id { get; init; }
    public required HistoryLine Line { get; init; }
    public required string Test { get; init; }
    public required string Icon { get; init; }
    public required string Result { get; init; }
    public string Up { get; init; } = "";
    public string Down { get; init; } = "";
    public required string Power { get; init; }
    public required string When { get; init; }
    public Thickness Edge { get; init; }
}

public sealed class DeviceRow
{
    public Guid Id { get; init; }
    public required string Name { get; init; }
    public required string Score { get; init; }
    public double Share { get; init; }
    public bool Mine { get; init; }
    public Visibility CanRemove => Mine ? Visibility.Collapsed : Visibility.Visible;
    public string RemoveLabel => $"Remove {Name}";
}

public sealed partial class HomePage : Page
{
    public HomePage()
    {
        InitializeComponent();
        PcName.Text = ThisPc.Name;
        Loaded += (_, _) =>
        {
            App.Store.Changed += ShowRuns;
            App.Session.Changed += ShowRunButton;
            App.Monitor.Changed += ShowNow;
            ShowRuns();
            ShowRunButton();
            ShowNow();
        };
        Unloaded += (_, _) =>
        {
            App.Store.Changed -= ShowRuns;
            App.Session.Changed -= ShowRunButton;
            App.Monitor.Changed -= ShowNow;
        };
    }

    void ShowAbout()
    {
        var c = ThisPc.Conditions(null);
        var power = c.PluggedIn switch { true => "plugged in", false => "on battery", null => null };
        PcAbout.Text = string.Join(", ", new[] { ThisPc.Processor, $"{ThisPc.MemoryGb} GB memory", ThisPc.Windows, power }.Where(s => s is not null));
    }

    void ShowRunButton()
    {
        var running = App.Session.Busy;
        RunText.Text = running ? "Show the running test" : "Run PF Bench";
        RunIcon.Visibility = running ? Visibility.Collapsed : Visibility.Visible;
    }

    void ShowRuns()
    {
        var latest = App.Store.Latest;
        FirstCard.Visibility = latest is null ? Visibility.Visible : Visibility.Collapsed;
        ScoreCard.Visibility = latest is null ? Visibility.Collapsed : Visibility.Visible;
        var lines = History.Lines(App.Store);
        NoRuns.Visibility = lines.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        if (latest is not null)
        {
            var before = App.Store.Before(latest);
            Set(Single, SingleChange, latest.SingleCore, before?.SingleCore);
            Set(Multi, MultiChange, latest.MultiCore, before?.MultiCore);
            Set(Graphics, GraphicsChange, latest.Graphics, before?.Graphics);
            // How well the PC stays fast says more than memory speed, once that test has been run.
            if (App.Store.Throttles.FirstOrDefault() is { } hot)
            {
                FourthName.Text = "Speed kept when hot";
                Memory.Text = $"{hot.Kept * 100:0}%";
                MemoryChange.Text = $"Over {hot.Minutes} minutes";
            }
            else
            {
                FourthName.Text = "Memory";
                Set(Memory, MemoryChange, latest.Memory, before?.Memory);
            }
        }
        Runs.ItemsSource = lines.Take(7).Select((l, i) => new RunRow
        {
            Id = l.Id, Line = l, Test = l.Test, Result = l.Result, Power = l.Power, When = Wording.When(l.At, DateTimeOffset.Now), Edge = new Thickness(0, i == 0 ? 0 : 1, 0, 0),
            Icon = l.Kind switch { Kind.Volume => "\uF158", Kind.Throttle => "\uE9CA", Kind.Display => "\uE7F4", Kind.Keyboard => "\uE92E", Kind.Sound => "\uE767", _ => "\uEC4A" },
            Up = l.ChangePercent > 0 ? Wording.Signed(l.ChangePercent.Value) : "", Down = l.ChangePercent <= 0 ? Wording.Signed(l.ChangePercent.Value) : "",
        }).ToList();
        ShowDevices(latest);
    }

    static void Set(TextBlock number, TextBlock change, int? now, int? before)
    {
        number.Text = Wording.Number(now);
        change.Text = now is { } n ? Wording.SinceLast(n, before) : "Skipped";
    }

    void ShowDevices(BenchRun? latest)
    {
        var others = App.Store.Devices;
        NoDevices.Visibility = others.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        var top = Math.Max(latest?.SingleCore ?? 0, others.Select(d => d.SingleCore).DefaultIfEmpty(0).Max()) * 1.08;
        var rows = new List<DeviceRow>();
        if (latest is not null) rows.Add(new() { Name = "This PC", Mine = true, Score = Wording.Number(latest.SingleCore), Share = latest.SingleCore / top });
        rows.AddRange(others.OrderByDescending(d => d.SingleCore).Select(d => new DeviceRow { Id = d.Id, Name = d.Name, Score = Wording.Number(d.SingleCore), Share = d.SingleCore / top }));
        Devices.ItemsSource = rows;
    }

    void ShowNow()
    {
        ShowAbout();
        if (App.Monitor.Latest is not { } r) return;
        var history = App.Monitor.History.TakeLast(LiveMonitor.Minute).ToList();
        const int room = LiveMonitor.Minute;
        var cpu = r.CpuLoad < 0 ? "Not available" : $"{r.CpuLoad:0}%";
        CpuNow.Text = r.CpuMhz > 0 ? $"{r.CpuMhz / 1000:0.0} GHz, {cpu}" : cpu;
        GpuNow.Text = r.GpuLoad < 0 ? "Not available" : $"{r.GpuLoad:0}%";
        MemoryNow.Text = $"{r.MemoryUsed / 1073741824.0:0.0} of {ThisPc.MemoryGb} GB";
        DiskNow.Text = r.DiskBytesPerSecond < 0 ? "Not available" : Wording.Bytes(r.DiskBytesPerSecond);
        CpuGraph.Show([.. history.Select(x => x.CpuLoad)], 100, room, $"Processor over the last minute, now {CpuNow.Text}");
        GpuGraph.Show([.. history.Select(x => x.GpuLoad)], 100, room, $"Graphics over the last minute, now {GpuNow.Text}");
        MemoryGraph.Show([.. history.Select(x => x.MemoryUsed * 100.0 / x.MemoryTotal)], 100, room, $"Memory over the last minute, now {MemoryNow.Text}");
        // Storage has no natural top, so it scales to the busiest moment, and never below 10 MB/s.
        DiskGraph.Show([.. history.Select(x => x.DiskBytesPerSecond)], Math.Max(10_000_000, history.Max(x => x.DiskBytesPerSecond) * 1.1), room, $"Storage over the last minute, now {DiskNow.Text}");
    }

    void OnSize(object sender, SizeChangedEventArgs e)
    {
        // Under this width the live readings go below the list instead of beside it.
        var stacked = e.NewSize.Width < 860;
        SideColumn.Width = new GridLength(stacked ? 0 : 300);
        Middle.ColumnSpacing = stacked ? 0 : 16;
        Middle.RowSpacing = stacked ? 16 : 0;
        Grid.SetColumn(NowCard, stacked ? 0 : 1);
        Grid.SetRow(NowCard, stacked ? 1 : 0);
    }

    void OnRun(object sender, RoutedEventArgs e)
    {
        if (App.Session.Busy) App.Window.ShowRunning(); else App.Window.RunBench();
    }

    void OnMini(object sender, RoutedEventArgs e) => MiniWindow.Open();
    void OnOpenRun(object sender, ItemClickEventArgs e) => App.Window.OpenResult(((RunRow)e.ClickedItem).Line);
    static HistoryLine? Tagged(object sender) => History.Lines(App.Store).FirstOrDefault(l => l.Id == (Guid)((FrameworkElement)sender).Tag);
    void OnMenuOpen(object sender, RoutedEventArgs e) { if (Tagged(sender) is { } line) App.Window.OpenResult(line); }
    void OnMenuCopy(object sender, RoutedEventArgs e)
    {
        if (Tagged(sender) is not { } line) return;
        if (App.Store.Find(line.Id) is { } run) Sharing.Copy(run); else Sharing.Copy($"{line.Test} on {ThisPc.Name}: {line.Result}. Tested with PF Labs, phonefuturist.com");
    }
    async void OnMenuDelete(object sender, RoutedEventArgs e) { if (App.Store.FindAny((Guid)((FrameworkElement)sender).Tag) is { } record) await Dialogs.Delete(XamlRoot, ActualTheme, record); }
    async void OnExport(object sender, RoutedEventArgs e) => await Sharing.Export(App.Store.Runs);
    void OnRemoveDevice(object sender, RoutedEventArgs e) => App.Store.DeleteDevice((Guid)((FrameworkElement)sender).Tag);
    async void OnAddDevice(object sender, RoutedEventArgs e) { if (await Dialogs.AddDevice(XamlRoot, ActualTheme) is { } device) App.Store.Add(device); }
}
