using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs;

/// <summary>A small monitor that stays on top of other apps. Shows the running test when there is one.</summary>
public sealed partial class MiniWindow : Window
{
    static MiniWindow? open;

    public static void Open()
    {
        open ??= new MiniWindow();
        open.Activate();
    }

    public static void CloseIfOpen() => open?.Close();
    public static void ApplyTheme(ElementTheme theme) { if (open is not null) open.Root.RequestedTheme = theme; }

    MiniWindow()
    {
        InitializeComponent();
        ExtendsContentIntoTitleBar = true;
        SetTitleBar(Grip);
        AppWindow.SetIcon(Path.Combine(AppContext.BaseDirectory, "Assets", "AppIcon.ico"));
        AppWindow.SetPresenter(AppWindowPresenterKind.CompactOverlay);
        var scale = Native.Dpi(WinRT.Interop.WindowNative.GetWindowHandle(this)) / 96.0;
        var area = DisplayArea.GetFromWindowId(App.Window.AppWindow.Id, DisplayAreaFallback.Nearest).WorkArea;
        int w = (int)(344 * scale), h = (int)(268 * scale), gap = (int)(24 * scale);
        AppWindow.MoveAndResize(new(area.X + area.Width - w - gap, area.Y + gap, w, h));
        if (App.Window.Content is FrameworkElement main) Root.RequestedTheme = main.ActualTheme;
        AppWindow.TitleBar.PreferredTheme = Root.RequestedTheme == ElementTheme.Light ? TitleBarTheme.Light : TitleBarTheme.Dark;
        App.Monitor.Changed += Show;
        Closed += (_, _) => { App.Monitor.Changed -= Show; open = null; };
        Show();
    }

    void Show()
    {
        if (App.Monitor.Latest is not { } r) return;
        var s = App.Session;
        Heading.Text = s.Busy ? $"{s.Title}, {s.Overall * 100:0}%" : "Monitor";
        Big.Text = r.CpuMhz > 0 ? $"{r.CpuMhz / 1000:0.0}" : $"{Math.Max(0, r.CpuLoad):0}";
        Unit.Text = r.CpuMhz > 0 ? "GHz" : "% busy";
        Side.Text = r.SensorC > 0 ? $"{r.SensorC:0} °C" : r.CpuLoad >= 0 ? $"{r.CpuLoad:0}% busy" : "";
        var load = App.Monitor.History.TakeLast(LiveMonitor.Minute).Select(x => x.CpuLoad).ToList();
        Line.Show(load, 100, LiveMonitor.Minute, $"Processor load over the last minute, now {r.CpuLoad:0} percent");
        Rows.Show(("Memory", $"{r.MemoryUsed / 1073741824.0:0.0} of {ThisPc.MemoryGb} GB"), ("Graphics", r.GpuLoad >= 0 ? $"{r.GpuLoad:0}%" : null));
    }
}
