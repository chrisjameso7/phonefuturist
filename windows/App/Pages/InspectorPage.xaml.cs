using System.Globalization;
using System.Net.NetworkInformation;
using System.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Controls;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs.Pages;

public sealed partial class InspectorPage : Page
{
    /// <param name="Graph">What the graph follows, or null for a part that doesn't change.</param>
    /// <param name="Top">The value at the top of the graph.</param>
    sealed record Part(string Name, Func<string> Now, Func<Reading, double>? Graph, Func<IReadOnlyList<double>, double> Top, string GraphName, Action<InspectorPage> Show)
    {
        public Graph Small { get; } = new() { Width = 62, Height = 38 };
        public TextBlock Value { get; } = Styles.Text("", "PfSmall");
    }

    static Reading? R => App.Monitor.Latest;
    static string Percent(double v) => v < 0 ? "Not available" : $"{v:0}%";
    static string Gb(double bytes) => $"{bytes / 1073741824.0:0.0} GB";
    static double Busy(IReadOnlyList<double> v, double least) => Math.Max(least, v.DefaultIfEmpty(0).Max() * 1.15);

    readonly List<Part> parts = [];
    readonly List<(Graph Graph, TextBlock Speed)> cores = [];

    public InspectorPage()
    {
        InitializeComponent();
        parts.Add(new("Processor", () => R is { } r ? r.CpuMhz > 0 ? $"{r.CpuMhz / 1000:0.0} GHz, {Percent(r.CpuLoad)}" : Percent(r.CpuLoad) : "Reading", r => r.CpuLoad, _ => 100, "Load", p => p.ShowProcessor()));
        parts.Add(new("Graphics", () => R is { } r ? Percent(r.GpuLoad) : "Reading", r => r.GpuLoad, _ => 100, "Load", p => p.ShowGraphics()));
        parts.Add(new("Memory", () => R is { } r ? $"{Gb(r.MemoryUsed)} of {ThisPc.MemoryGb} GB" : "Reading", r => r.MemoryUsed * 100.0 / Math.Max(1, r.MemoryTotal), _ => 100, "In use", p => p.ShowMemory()));
        parts.Add(new("Storage", () => R is { DiskBytesPerSecond: >= 0 } r ? Wording.Bytes(r.DiskBytesPerSecond) : "Reading", r => r.DiskBytesPerSecond, v => Busy(v, 10_000_000), "Reading and writing", p => p.ShowStorage()));
        if (ThisPc.Battery() is not null) parts.Add(new("Battery", () => ThisPc.Battery() is { FullChargeCapacityInMilliwattHours: > 0 and { } full, RemainingCapacityInMilliwattHours: { } left } ? $"{Math.Min(100, left * 100.0 / full):0}%" : "", null, _ => 1, "", p => p.ShowBattery()));
        parts.Add(new("Display", () => ThisPc.Screen() is { } s ? $"{s.Width} × {s.Height}, {s.Hz} Hz" : "", null, _ => 1, "", p => p.ShowDisplay()));
        parts.Add(new("Network", () => Network.Speed is { } n ? Wording.Bytes(n.Down + n.Up) : "Not connected", _ => 0, v => Busy(v, 125_000), "Sent and received", p => p.ShowNetwork()));

        foreach (var part in parts)
        {
            var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Styles.Text(part.Name), part.Value } };
            var item = new Grid { ColumnSpacing = 12, Height = 58, Children = { part.Small, words } };
            item.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(62) });
            item.ColumnDefinitions.Add(new ColumnDefinition());
            Grid.SetColumn(words, 1);
            if (part.Graph is null) part.Small.Opacity = 0;
            var holder = new ListViewItem { Content = item, Padding = new Thickness(8, 0, 8, 0), CornerRadius = new CornerRadius(4) };
            AutomationProperties.SetName(holder, part.Name);
            Parts.Items.Add(holder);
        }
        Loaded += (_, _) => { App.Monitor.WatchCores = true; App.Monitor.Changed += Tick; Parts.SelectedIndex = Parts.SelectedIndex < 0 ? 0 : Parts.SelectedIndex; Tick(); };
        Unloaded += (_, _) => { App.Monitor.WatchCores = false; App.Monitor.Changed -= Tick; };
    }

    Part Chosen => parts[Math.Max(0, Parts.SelectedIndex)];

    void OnPart(object sender, SelectionChangedEventArgs e)
    {
        Heading.Text = Chosen.Name;
        About.Text = "";
        GraphArea.Visibility = Chosen.Graph is null ? Visibility.Collapsed : Visibility.Visible;
        CoreArea.Visibility = Chosen.Name == "Processor" ? Visibility.Visible : Visibility.Collapsed;
        Tick();
    }

    IReadOnlyList<double> Values(Part p, int count) => p.Name == "Network" ? [.. Network.History.TakeLast(count)] : p.Graph is null ? [] : [.. App.Monitor.History.TakeLast(count).Select(p.Graph)];

    void Tick()
    {
        Network.Sample();
        foreach (var p in parts)
        {
            p.Value.Text = p.Now();
            if (p.Graph is null) continue;
            var minute = Values(p, LiveMonitor.Minute);
            p.Small.Show(minute, p.Top(minute), LiveMonitor.Minute, $"{p.Name} over the last minute");
        }
        var chosen = Chosen;
        if (chosen.Graph is not null)
        {
            var all = Values(chosen, LiveMonitor.Kept);
            var top = chosen.Top(all);
            GraphName.Text = chosen.GraphName;
            GraphTop.Text = top == 100 ? "100%" : Wording.Bytes(top);
            Big.Show(all, top, LiveMonitor.Kept, $"{chosen.Name} over six minutes, now {chosen.Now()}");
        }
        chosen.Show(this);
    }

    void ShowProcessor()
    {
        About.Text = ThisPc.Processor ?? "";
        if (R is not { } r) return;
        var stats = new List<(string, string, string)> { ("Load", Percent(r.CpuLoad), "of the whole processor"), ("Speed", r.CpuMhz > 0 ? $"{r.CpuMhz / 1000:0.0}" : "–", "GHz on average") };
        if (r.SensorC > 0) stats.Add(("Built-in sensor", $"{r.SensorC:0}°", "Celsius, near the processor"));
        stats.Add(("On for", $"{TimeSpan.FromMilliseconds(Environment.TickCount64):d\\d\\ hh\\:mm}", "since Windows started"));
        Numbers.Show([.. stats]);
        var c = ThisPc.Caches;
        Details.Show(("Model", ThisPc.Processor), ("Cores", $"{ThisPc.CoreCount.Cores}"), ("Threads", $"{ThisPc.CoreCount.Threads}"), ("Base speed", ThisPc.BaseMhz is { } mhz ? $"{mhz / 1000.0:0.0} GHz" : null),
            ("Level 1 cache", c[0] > 0 ? $"{c[0] / 1024} KB" : null), ("Level 2 cache", c[1] > 0 ? $"{c[1] / 1048576.0:0.#} MB" : null), ("Level 3 cache", c[2] > 0 ? $"{c[2] / 1048576.0:0.#} MB" : null),
            ("Type", System.Runtime.InteropServices.RuntimeInformation.OSArchitecture.ToString()));

        var loads = App.Monitor.CoreLoads;
        if (cores.Count != loads.Count) BuildCores(loads.Count);
        for (var i = 0; i < loads.Count; i++)
        {
            var speed = i < App.Monitor.CoreMhz.Count && App.Monitor.CoreMhz[i] > 0 ? $"{App.Monitor.CoreMhz[i] / 1000:0.0} GHz" : "";
            cores[i].Speed.Text = speed;
            cores[i].Graph.Show([.. loads[i]], 100, LiveMonitor.Minute, $"Core {i + 1}, {loads[i].LastOrDefault():0} percent, {speed}");
        }
    }

    void BuildCores(int count)
    {
        cores.Clear();
        Cores.Children.Clear();
        Cores.RowDefinitions.Clear();
        Cores.ColumnDefinitions.Clear();
        // Four across for most laptops, eight for the big ones.
        var across = count > 16 ? 8 : 4;
        for (var i = 0; i < across; i++) Cores.ColumnDefinitions.Add(new ColumnDefinition());
        for (var i = 0; i < count; i++)
        {
            if (i % across == 0) Cores.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            var graph = new Graph { Height = count > 16 ? 48 : 74 };
            var speed = Styles.Text("", "PfSmall");
            speed.HorizontalAlignment = HorizontalAlignment.Right;
            var under = new Grid { Children = { Styles.Text(count > 16 ? $"{i + 1}" : $"Core {i + 1}", "PfSmall"), speed } };
            var cell = new StackPanel { Spacing = 4, Children = { graph, under } };
            Grid.SetRow(cell, i / across);
            Grid.SetColumn(cell, i % across);
            Cores.Children.Add(cell);
            cores.Add((graph, speed));
        }
    }

    void ShowGraphics()
    {
        var chips = ThisPc.GraphicsChips;
        About.Text = chips.Count > 0 ? chips[0].Name : "No graphics processor found";
        if (R is { } r)
            Numbers.Show(("Load", Percent(r.GpuLoad), "busiest part of the chip"), ("Its own memory", r.GpuMemory >= 0 ? $"{r.GpuMemory / 1073741824.0:0.0}" : "–", "GB in use"));
        Details.Show([.. chips.SelectMany((g, i) => new (string, string?)[]
        {
            (chips.Count > 1 ? $"Chip {i + 1}" : "Chip", g.Name),
            ("Memory", g.Dedicated > 512UL << 20 ? Gb(g.Dedicated) : $"Shares up to {Gb(g.Shared)} with the PC"),
            ("Driver", g.DriverVersion),
        })]);
    }

    void ShowMemory()
    {
        var (modules, slots) = ThisPc.Sticks;
        About.Text = MemoryModules.Describe(modules) ?? $"{ThisPc.MemoryGb} GB";
        if (R is { } r) Numbers.Show(("In use", $"{r.MemoryUsed * 100.0 / Math.Max(1, r.MemoryTotal):0}%", Gb(r.MemoryUsed)), ("Free for apps", $"{(r.MemoryTotal - r.MemoryUsed) / 1073741824.0:0.0}", "GB"));
        Details.Show([("Installed", $"{ThisPc.MemoryGb} GB"), ("Type", modules.Count > 0 ? modules[0].Type : null), ("Speed", modules.Count > 0 && modules[0].SpeedMts > 0 ? $"{modules[0].SpeedMts} MT/s" : null),
            ("Slots", slots > 0 ? $"{modules.Count} of {slots} used" : null), .. modules.Select((m, i) => ($"Stick {i + 1}", (string?)$"{m.Mb / 1024.0:0.#} GB{(m.Maker is null ? "" : $", {m.Maker}")}"))]);
    }

    void ShowStorage()
    {
        About.Text = ThisPc.Drives.Count > 0 ? $"{ThisPc.Drives[0].Name}, {ThisPc.Drives[0].Kind}" : "";
        if (R is { } r) Numbers.Show(("Reading", r.DiskRead >= 0 ? Wording.Bytes(r.DiskRead) : "–", "all drives"), ("Writing", r.DiskWrite >= 0 ? Wording.Bytes(r.DiskWrite) : "–", "all drives"));
        var volumes = DriveInfo.GetDrives().Where(d => d is { IsReady: true, DriveType: DriveType.Fixed or DriveType.Removable });
        Details.Show([.. ThisPc.Drives.Select((d, i) => (ThisPc.Drives.Count > 1 ? $"Drive {i + 1}" : "Drive", (string?)$"{d.Name}, {d.Bytes / 1e9:0} GB, {d.Kind}")),
            .. volumes.Select(v => ($"{v.Name.TrimEnd('\\')} {v.VolumeLabel}".Trim(), (string?)$"{v.AvailableFreeSpace / 1e9:0} GB free of {v.TotalSize / 1e9:0} GB"))]);
    }

    void ShowBattery()
    {
        if (ThisPc.Battery() is not { } b) return;
        double? design = b.DesignCapacityInMilliwattHours, full = b.FullChargeCapacityInMilliwattHours, left = b.RemainingCapacityInMilliwattHours, rate = b.ChargeRateInMilliwatts;
        About.Text = b.Status switch { global::Windows.System.Power.BatteryStatus.Charging => "Charging", global::Windows.System.Power.BatteryStatus.Discharging => "On battery", _ => "Plugged in" };
        Numbers.Show(
            ("Charge", left is { } l && full is > 0 ? $"{Math.Min(100, l * 100 / full.Value):0}%" : "–", "right now"),
            ("Health", design is > 0 && full is { } f ? $"{Math.Min(100, f * 100 / design.Value):0}%" : "–", "of what it held when new"),
            (rate < 0 ? "PC is using" : "Charging at", rate is { } w and not 0 ? $"{Math.Abs(w) / 1000:0.0}" : "–", "watts"));
        Details.Show(("Held when new", design is { } d ? $"{d / 1000:0.0} Wh" : null), ("Holds now", full is { } h ? $"{h / 1000:0.0} Wh" : null), ("Left", left is { } x ? $"{x / 1000:0.0} Wh" : null),
            ("At this rate", rate < 0 && left is { } y ? $"{TimeSpan.FromHours(y / -rate.Value):h\\ \\h\\ mm\\ \\m\\i\\n} left" : null));
    }

    void ShowDisplay()
    {
        var s = ThisPc.Screen();
        About.Text = "The main screen";
        Numbers.Show(("Resolution", s is { } r ? $"{r.Width} × {r.Height}" : "–", "pixels"), ("Refresh rate", s is { Hz: > 1 } h ? $"{h.Hz}" : "–", "times a second"));
        Details.Show(("Scaling", $"{Math.Round(Native.Dpi(App.Window.Handle) / 0.96)}%"), ("Shape", s is { } a ? Shape(a.Width, a.Height) : null),
            ("Screens connected", $"{Microsoft.UI.Windowing.DisplayArea.FindAll().Count}"), ("Last display test", App.Store.Checks.FirstOrDefault(c => c.Kind == HandsOnCheck.Display) is { } c ? $"{(c.Clean ? "No faults" : c.Detail)}, {Wording.When(c.At, DateTimeOffset.Now)}" : "Not run yet"));
    }

    static string Shape(int w, int h) => (w / (double)h) switch { > 1.59 and < 1.61 => "16:10", > 1.77 and < 1.79 => "16:9", > 1.49 and < 1.51 => "3:2", > 1.32 and < 1.34 => "4:3", > 2.3 and < 2.45 => "21:9", var x => $"{x:0.00}:1" };

    void ShowNetwork()
    {
        var a = Network.Adapter;
        About.Text = a?.Description ?? "Not connected";
        Numbers.Show(("Downloading", Network.Speed is { } d ? Wording.Bytes(d.Down) : "–", "right now"), ("Uploading", Network.Speed is { } u ? Wording.Bytes(u.Up) : "–", "right now"));
        Details.Show(("Connection", a?.NetworkInterfaceType switch { NetworkInterfaceType.Wireless80211 => "Wi-Fi", NetworkInterfaceType.Ethernet => "Cable", null => null, var t => t.ToString() }),
            ("Link speed", a is { Speed: > 0 } ? $"{a.Speed / 1e6:N0} Mbps" : null), ("Adapter", a?.Description));
    }

    void OnMini(object sender, RoutedEventArgs e) => MiniWindow.Open();

    async void OnSave(object sender, RoutedEventArgs e)
    {
        var text = new StringBuilder("seconds_ago,processor_percent,processor_mhz,graphics_percent,memory_gb,disk_bytes_per_second,sensor_c\r\n");
        var all = App.Monitor.History.ToList();
        for (var i = 0; i < all.Count; i++)
        {
            var r = all[i];
            string N(double v) => v < 0 ? "" : v.ToString("0.##", CultureInfo.InvariantCulture);
            text.AppendJoin(',', N((all.Count - 1 - i) / 2.0), N(r.CpuLoad), N(r.CpuMhz), N(r.GpuLoad), N(r.MemoryUsed / 1073741824.0), N(r.DiskBytesPerSecond), N(r.SensorC)).Append("\r\n");
        }
        await Sharing.Save($"PF Labs log {DateTime.Now:yyyy-MM-dd HHmm}", "Spreadsheet (CSV)", ".csv", text.ToString());
    }

    /// <summary>Traffic on the connection in use, from the adapter's own counters.</summary>
    static class Network
    {
        static readonly Queue<double> history = new();
        static (string Id, long Down, long Up, long At)? last;
        static long lookedAt;
        public static IReadOnlyCollection<double> History => history;
        public static (double Down, double Up)? Speed { get; private set; }
        public static NetworkInterface? Adapter { get; private set; }

        public static void Sample()
        {
            var now = Environment.TickCount64;
            if (last is { } l && now - l.At < 400) return;
            // Finding the adapter is slow, so only every five seconds.
            if (Adapter is null || now - lookedAt > 5000)
            {
                lookedAt = now;
                try { Adapter = NetworkInterface.GetAllNetworkInterfaces().FirstOrDefault(n => n.OperationalStatus == OperationalStatus.Up && n.NetworkInterfaceType is not (NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel) && n.GetIPProperties().GatewayAddresses.Count > 0); }
                catch (NetworkInformationException) { Adapter = null; }
            }
            if (Adapter is null) { (Speed, last) = (null, null); return; }
            var s = Adapter.GetIPStatistics();
            if (last is { } was && was.Id == Adapter.Id)
            {
                var seconds = (now - was.At) / 1000.0;
                Speed = (Math.Max(0, (s.BytesReceived - was.Down) / seconds), Math.Max(0, (s.BytesSent - was.Up) / seconds));
                history.Enqueue(Speed.Value.Down + Speed.Value.Up);
                while (history.Count > LiveMonitor.Kept) history.Dequeue();
            }
            last = (Adapter.Id, s.BytesReceived, s.BytesSent, now);
        }
    }
}
