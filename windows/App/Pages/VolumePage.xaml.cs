using System.Diagnostics;
using System.Runtime.InteropServices;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media.Imaging;
using Microsoft.UI.Xaml.Navigation;
using PFLabs.Core;
using PFLabs.Services;
using Windows.Graphics.Imaging;

namespace PFLabs.Pages;

public sealed partial class VolumePage : Page
{
    [LibraryImport("pfbench", StringMarshalling = StringMarshalling.Utf16)] private static partial nint pf_volume_open(nint panel, int allowSoftware, int width, int height, int steps, [Out] char[] name, int nameCapacity);
    [LibraryImport("pfbench")] private static partial void pf_volume_place(nint volume, float scale, float x, float y);
    [LibraryImport("pfbench")] private static partial int pf_volume_frame(nint volume, float seconds, int passes);
    [LibraryImport("pfbench")] private static partial int pf_volume_picture(nint volume, float seconds, [Out] byte[] bgra, int bytes);
    [LibraryImport("pfbench")] private static partial void pf_volume_close(nint volume, nint panel);

    /// <summary>Null name is the scored benchmark. More steps means finer ray tracing and more work.</summary>
    sealed record Level(string? Name, int Width, int Height, int Steps, int Seconds);
    static readonly Level[] Levels = App.Small
        ? [new(null, 320, 180, 48, 12), new("Light", 320, 180, 48, 30), new("Standard", 320, 180, 64, 30), new("Heavy", 320, 180, 96, 30)]
        : [new(null, 1280, 720, 96, 60), new("Light", 1280, 720, 96, 1200), new("Standard", 1920, 1080, 128, 1200), new("Heavy", 2560, 1440, 256, 1200)];

    static string PicturePath => Path.Combine(App.Options.DataFolder, "volume.png");

    nint volume;
    Level level = Levels[0];
    VolumeRun? shown;

    public VolumePage()
    {
        InitializeComponent();
        Loaded += (_, _) => App.Session.Changed += OnSession;
        Unloaded += (_, _) => { App.Session.Changed -= OnSession; if (App.Session.Active == Kind.Volume) App.Session.Stop(); };
    }

    protected override void OnNavigatedTo(NavigationEventArgs e) => Show(e.Parameter is Guid id ? App.Store.Volumes.FirstOrDefault(v => v.Id == id) : App.Store.Volumes.FirstOrDefault());

    void OnSession() => StartButton.IsEnabled = !App.Session.Busy;

    void Show(VolumeRun? run)
    {
        shown = run;
        Running.Visibility = Visibility.Collapsed;
        Still.Visibility = Visibility.Visible;
        OnSession();
        var failure = App.Session.Failure is { Kind: Kind.Volume } f ? f.Why : null;
        (FailureBar.IsOpen, FailureBar.Message) = (failure is not null, failure ?? "");
        Picture.Source = new BitmapImage { CreateOptions = BitmapCreateOptions.IgnoreImageCache, UriSource = File.Exists(PicturePath) ? new Uri(PicturePath) : new Uri("ms-appx:///Assets/volume.jpg") };
        Numbers.Visibility = GraphCard.Visibility = FactsCard.Visibility = DeleteButton.Visibility = run is null ? Visibility.Collapsed : Visibility.Visible;
        if (run is null)
        {
            Heading.Text = "PF Volume";
            About.Text = "One ray-traced scene with soft shadows, reflections and moving lights. It shows how fast your graphics are and whether they stay fast.";
            return;
        }
        Heading.Text = "PF Volume";
        About.Text = $"{Wording.When(run.At, DateTimeOffset.Now)} on {run.Graphics}, {(run.IsBenchmark ? "benchmark" : $"{run.Level!.ToLowerInvariant()} stress test")}";
        var before = App.Store.Volumes.FirstOrDefault(v => v.At < run.At && v.IsBenchmark);
        var numbers = new List<(string, string, string)>
        {
            ("Average", $"{run.AverageFps:0}", "frames a second"),
            ("Slowest moments", $"{run.LowFps:0}", "frames a second"),
            ("Stability", $"{run.Stability * 100:0}%", run.Stability >= 0.95 ? "Held its speed" : "Slowed down as it ran"),
        };
        if (run.IsBenchmark) numbers.Insert(0, ("Score", Wording.Number(run.Score), Wording.SinceLast(run.Score, before?.Score)));
        Numbers.Show([.. numbers]);
        GraphNote.Text = $"Best {run.Fps.Max():0}, over {Wording.Duration(run.Fps.Count)}";
        ResultGraph.Show(run.Fps, run.Fps.Max() * 1.15, 0, $"Frames per second over the run, best {run.Fps.Max():0}");
        Details.Show(("Graphics", run.Graphics), ("Picture", $"{run.Width} × {run.Height}"), ("Times drawn for each frame", Wording.Number(run.Passes)), ("Power", run.PluggedIn switch { true => "Plugged in", false => "On battery", null => "No battery" }),
            ("Compared with phones", "Not on the same scale. The PC draws a bigger picture."));
    }

    // ---- Running

    async void OnStart(object sender, RoutedEventArgs e) => await Run(Levels[Length.SelectedIndex]);
    public void StartBenchmark() => _ = Run(Levels[0]);
    void OnStop(object sender, RoutedEventArgs e) => App.Session.Stop();
    async void OnDelete(object sender, RoutedEventArgs e) { if (shown is not null && await Dialogs.Delete(XamlRoot, ActualTheme, shown)) Show(App.Store.Volumes.FirstOrDefault()); }

    nint Panel => ((WinRT.IWinRTObject)Scene).NativeObject.ThisPtr;

    async Task Run(Level chosen)
    {
        if (App.Session.BeginVolume() is not { } stop) return;
        level = chosen;
        App.Window.HideSidebar(true);
        Still.Visibility = Visibility.Collapsed;
        Running.Visibility = Visibility.Visible;
        Clock.Text = "Getting ready";
        FpsNow.Text = "0";
        Live.Show();
        LiveGraph.Show([], 1, level.Seconds, "Frames per second");
        await Task.Delay(250);  // let the panel get its size

        var name = new char[128];
        volume = pf_volume_open(Panel, App.Options.AllowSoftwareGraphics ? 1 : 0, level.Width, level.Height, level.Steps, name, name.Length);
        if (volume == 0) { Finish(null, "This PC's graphics can't draw the scene. It needs Direct3D 11."); return; }
        var graphics = new string(name).TrimEnd('\0').Split('\0')[0].Trim();
        OnStageSize(this, null);
        var plugged = ThisPc.Conditions(null).PluggedIn;

        var (fps, passes, lost) = await Task.Run(() => Loop(stop));
        if (lost) { Finish(null, "The graphics driver restarted during the test."); return; }
        // The benchmark only counts whole. A stress test stopped early still says something after 20 seconds.
        var enough = level.Name is null ? fps.Count == level.Seconds : fps.Count >= 20;
        if (plugged == true && ThisPc.Conditions(null).PluggedIn == false) plugged = false;
        Finish(enough ? new VolumeRun(Guid.NewGuid(), DateTimeOffset.Now, level.Name, level.Seconds, passes, level.Width, level.Height, graphics, fps, plugged) : null);
    }

    void Finish(VolumeRun? run, string? failure = null)
    {
        if (volume != 0) pf_volume_close(volume, Panel);
        volume = 0;
        App.Window.HideSidebar(false);
        App.Session.EndVolume(run, failure);
        Show(run ?? App.Store.Volumes.FirstOrDefault());
    }

    (List<double> Fps, int Passes, bool Lost) Loop(CancellationToken stop)
    {
        var clock = Stopwatch.StartNew();
        var fps = new List<double>();
        var passes = 1;
        double Measure(double seconds)
        {
            var from = clock.Elapsed.TotalSeconds;
            var frames = 0;
            double now;
            do
            {
                if (pf_volume_frame(volume, (float)clock.Elapsed.TotalSeconds, passes) == 0) return -1;
                frames++;
                now = clock.Elapsed.TotalSeconds;
            } while (now - from < seconds && !stop.IsCancellationRequested);
            return frames / (now - from);
        }

        if (Measure(1) < 0) return (fps, passes, true);  // warm-up
        // As on the phone: draw the scene more times per frame until it runs below 45, so a fast chip isn't held back by the screen.
        if (level.Name is null)
            while (!stop.IsCancellationRequested && passes < 4096)
            {
                var speed = Measure(1);
                if (speed < 0) return (fps, passes, true);
                if (speed < 45) break;
                passes *= 2;
            }
        while (fps.Count < level.Seconds && !stop.IsCancellationRequested)
        {
            var speed = Measure(1);
            if (speed < 0) return (fps, passes, true);
            if (stop.IsCancellationRequested) break;
            fps.Add(speed);
            var soFar = fps.ToArray();
            var drawn = passes;
            DispatcherQueue.TryEnqueue(() => ShowLive(soFar, drawn));
            if (fps.Count == 5) Keep((float)clock.Elapsed.TotalSeconds);
        }
        return (fps, passes, false);
    }

    void ShowLive(double[] fps, int passes)
    {
        if (volume == 0) return;
        if (App.Window.AppWindow.Presenter is OverlappedPresenter { State: OverlappedPresenterState.Minimized }) { App.Session.Stop(); return; }
        var run = new VolumeRun(Guid.Empty, DateTimeOffset.Now, level.Name, level.Seconds, passes, level.Width, level.Height, "", fps, null);
        Clock.Text = $"{TimeSpan.FromSeconds(fps.Length):mm\\:ss} of {TimeSpan.FromSeconds(level.Seconds):mm\\:ss}";
        Along.To = fps.Length / (double)level.Seconds;
        FpsNow.Text = $"{fps[^1]:0}";
        LiveGraph.Show(fps.TakeLast(120).ToArray(), fps.Max() * 1.15, Math.Min(level.Seconds, 120), $"Frames per second, now {fps[^1]:0}");
        var r = App.Monitor.Latest;
        Live.Show(("Score so far", level.Name is null ? Wording.Number(run.Score) : null), ("Slowest moments", $"{run.LowFps:0} a second"), ("Stability", fps.Length >= 20 ? $"{run.Stability * 100:0}%" : null),
            ("Drawn for each frame", passes == 1 ? "Once" : $"{passes} times"), ("Graphics load", r is { GpuLoad: >= 0 } ? $"{r.Value.GpuLoad:0}%" : null), ("Battery drain", ThisPc.Battery()?.ChargeRateInMilliwatts is < 0 and { } mw ? $"{-mw / 1000.0:0.0} W" : null));
        SceneNote.Text = $"{level.Width} × {level.Height}, ray traced";
        App.Session.VolumeProgress(fps.Length / (double)level.Seconds);
    }

    /// <summary>Keeps one frame, for the top of the result.</summary>
    void Keep(float seconds)
    {
        var pixels = new byte[level.Width * level.Height * 4];
        if (pf_volume_picture(volume, seconds, pixels, pixels.Length) == 0) return;
        _ = Task.Run(async () =>
        {
            using var file = File.Create(PicturePath);
            var encoder = await BitmapEncoder.CreateAsync(BitmapEncoder.PngEncoderId, file.AsRandomAccessStream());
            encoder.SetPixelData(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Ignore, (uint)level.Width, (uint)level.Height, 96, 96, pixels);
            await encoder.FlushAsync();
        });
    }

    /// <summary>Fills the space with the picture, keeping its shape and cropping the edges.</summary>
    void OnStageSize(object sender, SizeChangedEventArgs? e)
    {
        if (volume == 0 || Stage.ActualWidth < 1) return;
        double w = Stage.ActualWidth, h = Stage.ActualHeight, scale = Math.Max(w / level.Width, h / level.Height);
        pf_volume_place(volume, (float)scale, (float)((w - level.Width * scale) / 2), (float)((h - level.Height * scale) / 2));
        Stage.Clip = new Microsoft.UI.Xaml.Media.RectangleGeometry { Rect = new(0, 0, w, h) };
    }
}
