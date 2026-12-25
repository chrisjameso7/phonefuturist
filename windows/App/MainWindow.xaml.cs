using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Navigation;
using PFLabs.Core;
using PFLabs.Pages;
using PFLabs.Services;

namespace PFLabs;

public sealed partial class MainWindow : Window
{
    readonly Taskbar taskbar;
    bool narrow, following;

    public nint Handle { get; }

    public MainWindow()
    {
        InitializeComponent();
        Handle = WinRT.Interop.WindowNative.GetWindowHandle(this);
        taskbar = new Taskbar(Handle);

        ExtendsContentIntoTitleBar = true;
        SetTitleBar(Bar);
        AppWindow.TitleBar.PreferredHeightOption = TitleBarHeightOption.Tall;
        AppWindow.SetIcon(Path.Combine(AppContext.BaseDirectory, "Assets", "AppIcon.ico"));
        Place();
        ApplyTheme(App.Options.Theme ?? App.Store.Settings.Theme);

        App.Session.Changed += ShowProgress;
        App.Session.Finished += (kind, id, result) =>
        {
            Notices.TestEnded(kind switch { Kind.Volume => "PF Volume", Kind.Throttle => "Throttle test", _ => "PF Bench" }, id, result);
            // Go to the result unless they've wandered off to another page.
            if (kind == Kind.Bench && Pages.Content is BenchPage page) page.Show(id);
        };
        Root.SizeChanged += (_, e) => FitSidebar(e.NewSize.Width);
        Nav.PointerEntered += OnPointerOverSidebar;
        Nav.PointerMoved += OnPointerOverSidebar;
        AppWindow.Changed += (_, _) => App.Monitor.Paused = !App.Session.Busy && AppWindow.Presenter is OverlappedPresenter { State: OverlappedPresenterState.Minimized };

        // The settings item only exists once the sidebar has loaded, so its highlight waits until then.
        Nav.Loaded += (_, _) => Highlight(Pages.CurrentSourcePageType);
        Closed += (_, _) => { App.Session.Stop(); MiniWindow.CloseIfOpen(); };
        Go(PageFor(App.Options.Page));
    }

    static Type PageFor(string? tag) => tag switch
    {
        "bench" => typeof(BenchPage), "volume" => typeof(VolumePage), "throttle" => typeof(ThrottlePage), "display" => typeof(DisplayPage), "keyboard" => typeof(KeyboardPage), "sound" => typeof(SpeakersPage),
        "inspector" => typeof(InspectorPage), "passport" => typeof(PassportPage), "leaderboard" => typeof(LeaderboardPage), "compare" => typeof(ComparePage), "settings" => typeof(SettingsPage), _ => typeof(HomePage),
    };

    /// <summary>Opens a page by its name in the sidebar.</summary>
    public void Open(string tag) => Go(PageFor(tag));

    public void RunFromCommandLine()
    {
        if (App.Options.Page == "volume") Pages.DispatcherQueue.TryEnqueue(() => (Pages.Content as VolumePage)?.StartBenchmark());
        else if (App.Options.Page == "throttle") App.Session.StartThrottle(5);
        else if (App.Options.Page == "mini") MiniWindow.Open();
        else if (App.Options.Page == "display") _ = DisplayWindow.Run(Handle);
        else if (App.Options.Page == "passport") (Pages.Content as PassportPage)?.Check();
        else RunBench();
    }

    /// <summary>Brings the window to the front, on a result if one is given.</summary>
    public void ComeForward(Guid? result)
    {
        if (AppWindow.Presenter is OverlappedPresenter { State: OverlappedPresenterState.Minimized } p) p.Restore();
        Activate();
        if (result is { } id && History.Lines(App.Store).FirstOrDefault(l => l.Id == id) is { } line) OpenResult(line);
    }

    public void OpenResult(HistoryLine line) => Go(line.Kind switch { Kind.Volume => typeof(VolumePage), Kind.Throttle => typeof(ThrottlePage), Kind.Display => typeof(DisplayPage), Kind.Keyboard => typeof(KeyboardPage), Kind.Sound => typeof(SpeakersPage), _ => typeof(BenchPage) }, line.Id);

    /// <summary>PF Volume uses the whole window while it runs.</summary>
    public void HideSidebar(bool hide) => Nav.IsPaneVisible = !hide;

    /// <summary>1280 × 800 in the middle of the screen, or less when the screen is smaller.</summary>
    void Place()
    {
        var scale = Native.Dpi(Handle) / 96.0;
        var area = DisplayArea.GetFromWindowId(AppWindow.Id, DisplayAreaFallback.Nearest).WorkArea;
        int w = Math.Min((int)(1280 * scale), area.Width), h = Math.Min((int)(800 * scale), area.Height);
        AppWindow.MoveAndResize(new(area.X + (area.Width - w) / 2, area.Y + (area.Height - h) / 2, w, h));
        if (AppWindow.Presenter is OverlappedPresenter p)
        {
            p.PreferredMinimumWidth = (int)(720 * scale);
            p.PreferredMinimumHeight = (int)(520 * scale);
        }
    }

    public void ApplyTheme(string theme)
    {
        Root.RequestedTheme = theme switch { "light" => ElementTheme.Light, "dark" => ElementTheme.Dark, _ => ElementTheme.Default };
        MiniWindow.ApplyTheme(Root.ActualTheme);
        AppWindow.TitleBar.PreferredTheme = theme switch { "light" => TitleBarTheme.Light, "dark" => TitleBarTheme.Dark, _ => TitleBarTheme.UseDefaultAppMode };
    }

    // ---- Sidebar. Pinned open it pushes the page; shrunk to icons it opens over the page, with live blur, when pointed at.

    void FitSidebar(double width)
    {
        narrow = width < 1000;
        Search.Width = Math.Clamp(width - 560, 160, 360);
        SetSidebar(open: !narrow && App.Store.Settings.SidebarOpen);
    }

    void SetSidebar(bool open)
    {
        var mode = open ? NavigationViewPaneDisplayMode.Left : NavigationViewPaneDisplayMode.LeftCompact;
        if (Nav.PaneDisplayMode == mode) return;
        Nav.PaneDisplayMode = mode;
        Nav.IsPaneOpen = open;
    }

    void OnTogglePane(TitleBar sender, object args)
    {
        if (narrow) { Nav.IsPaneOpen = !Nav.IsPaneOpen; return; }
        var open = Nav.PaneDisplayMode != NavigationViewPaneDisplayMode.Left;
        App.Store.Change(s => s with { SidebarOpen = open });
        SetSidebar(open);
    }

    void OnPointerOverSidebar(object sender, PointerRoutedEventArgs e)
    {
        if (Nav.PaneDisplayMode != NavigationViewPaneDisplayMode.LeftCompact || e.Pointer.PointerDeviceType == Microsoft.UI.Input.PointerDeviceType.Touch) return;
        var x = e.GetCurrentPoint(Nav).Position.X;
        if (!Nav.IsPaneOpen && x < Nav.CompactPaneLength) Nav.IsPaneOpen = true;
        else if (Nav.IsPaneOpen && x > Nav.OpenPaneLength + 8) Nav.IsPaneOpen = false;
    }

    // ---- Moving around

    void OnNavigate(NavigationView sender, NavigationViewSelectionChangedEventArgs args)
    {
        if (following) return;
        if (args.IsSettingsSelected) Go(typeof(SettingsPage));
        else if (args.SelectedItem is NavigationViewItem { Tag: string tag }) Open(tag);
    }

    void Go(Type page, object? with = null)
    {
        if (Pages.CurrentSourcePageType == page && with is null) return;
        Pages.Navigate(page, with, new Microsoft.UI.Xaml.Media.Animation.EntranceNavigationTransitionInfo());
    }

    /// <summary>Starts PF Bench and shows it.</summary>
    public void RunBench()
    {
        App.Session.StartBench();
        if (Pages.CurrentSourcePageType == typeof(BenchPage)) ((BenchPage)Pages.Content).ShowRunning();
        else Go(typeof(BenchPage));
    }

    void OnNavigated(object sender, NavigationEventArgs e)
    {
        Bar.IsBackButtonEnabled = Pages.CanGoBack;
        Highlight(e.SourcePageType);
    }

    void Highlight(Type page)
    {
        following = true;
        Nav.SelectedItem = page == typeof(SettingsPage) ? Nav.SettingsItem : Nav.MenuItems.OfType<NavigationViewItem>().FirstOrDefault(i => PageFor((string)i.Tag) == page);
        following = false;
    }

    void OnBack(TitleBar sender, object args) { if (Pages.CanGoBack) Pages.GoBack(); }

    // ---- Island and taskbar

    void ShowProgress()
    {
        var s = App.Session;
        Island.Visibility = s.Busy ? Visibility.Visible : Visibility.Collapsed;
        taskbar.Show(s.Busy ? s.Overall : null);
        if (!s.Busy) return;
        var percent = (int)Math.Round(s.Overall * 100);
        IslandRing.Value = percent;
        IslandText.Text = s.Stopping ? "Stopping" : $"{s.Title}, {percent}%";
        Microsoft.UI.Xaml.Automation.AutomationProperties.SetName(Island, s.Stopping ? $"{s.Title} is stopping" : $"{s.Title} is running, {percent} percent. Show it");
    }

    void OnIsland(object sender, RoutedEventArgs e) => ShowRunning();

    /// <summary>Goes to whichever test is running.</summary>
    public void ShowRunning()
    {
        if (App.Session.Active == Kind.Bench && Pages.Content is BenchPage page) page.ShowRunning();
        else Go(App.Session.Active switch { Kind.Volume => typeof(VolumePage), Kind.Throttle => typeof(ThrottlePage), _ => typeof(BenchPage) });
    }

    // ---- Search

    sealed record Hit(string Text, Action Open) { public override string ToString() => Text; }

    static IEnumerable<Hit> Hits(string query)
    {
        var pages = App.Window.Nav.MenuItems.OfType<NavigationViewItem>().Select(i => new Hit((string)i.Content, () => App.Window.Open((string)i.Tag)));
        IEnumerable<Hit> all =
        [
            .. pages, new("Run PF Bench", () => App.Window.RunBench()), new("Mini monitor", MiniWindow.Open), new("Settings", () => App.Window.Open("settings")),
            .. History.Lines(App.Store).Select(l => new Hit($"{l.Test}, {Wording.When(l.At, DateTimeOffset.Now)}: {l.Result}", () => App.Window.OpenResult(l))),
        ];
        return all.Where(h => h.Text.Contains(query, StringComparison.CurrentCultureIgnoreCase)).Take(8);
    }

    void OnSearchText(AutoSuggestBox sender, AutoSuggestBoxTextChangedEventArgs args)
    {
        if (args.Reason != AutoSuggestionBoxTextChangeReason.UserInput) return;
        var query = sender.Text.Trim();
        sender.ItemsSource = query.Length == 0 ? null : Hits(query) is var hits && hits.Any() ? hits.ToList() : new List<string> { "Nothing found" };
    }

    void OnSearch(AutoSuggestBox sender, AutoSuggestBoxQuerySubmittedEventArgs args)
    {
        var hit = args.ChosenSuggestion as Hit ?? (args.QueryText.Trim() is { Length: > 0 } q ? Hits(q).FirstOrDefault() : null);
        if (hit is null) return;
        sender.Text = "";
        sender.ItemsSource = null;
        hit.Open();
    }

    void OnFind(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args)
    {
        Search.Focus(FocusState.Keyboard);
        args.Handled = true;
    }
}

static partial class Native
{
    [System.Runtime.InteropServices.LibraryImport("user32")] private static partial uint GetDpiForWindow(nint window);
    public static uint Dpi(nint window) => GetDpiForWindow(window) is var dpi and > 0 ? dpi : 96;
}
