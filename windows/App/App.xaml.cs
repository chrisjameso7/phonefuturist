using Microsoft.UI.Xaml;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs;

public partial class App : Application
{
    public static MainWindow Window { get; private set; } = null!;
    public static RunStore Store { get; private set; } = null!;
    public static BenchSession Session { get; private set; } = null!;
    public static LiveMonitor Monitor { get; private set; } = null!;
    public static StartOptions Options { get; } = StartOptions.Read(Environment.GetCommandLineArgs());

    public App()
    {
        InitializeComponent();
        UnhandledException += (_, e) => Log(e.Exception);
        AppDomain.CurrentDomain.UnhandledException += (_, e) => Log(e.ExceptionObject);
    }

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        try
        {
            Store = new RunStore(Options.DataFolder);
            Session = new BenchSession(Store);
            Monitor = new LiveMonitor();
            Window = new MainWindow();
            Window.Activate();
            if (Options.RunNow) Window.RunBench();
        }
        catch (Exception e)
        {
            Log(e);
            throw;
        }
    }

    /// <summary>Crashes are written to a file on this PC and never sent anywhere.</summary>
    static void Log(object what)
    {
        try
        {
            Directory.CreateDirectory(Options.DataFolder);
            File.AppendAllText(Path.Combine(Options.DataFolder, "crash.log"), $"{DateTimeOffset.Now:O} {what}\n\n");
        }
        catch (IOException) { }
    }
}

/// <summary>Command-line switches, used by the CI machine to open the app on a given page.</summary>
public sealed record StartOptions(string DataFolder, string? Page, string? Theme, bool RunNow, bool AllowSoftwareGraphics)
{
    public static StartOptions Read(string[] args)
    {
        string? Value(string name) => Array.IndexOf(args, name) is var i and >= 0 && i + 1 < args.Length ? args[i + 1] : null;
        var folder = Value("--data") ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PhoneFuturist", "PF Labs");
        return new(Path.GetFullPath(folder), Value("--page"), Value("--theme"), args.Contains("--run"), args.Contains("--software-graphics"));
    }
}
