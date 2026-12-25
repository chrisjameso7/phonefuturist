using System.Runtime.InteropServices;
using Microsoft.UI.Dispatching;

namespace PFLabs.Services;

[StructLayout(LayoutKind.Sequential)]
public struct Reading
{
    /// <summary>Negative when Windows won't say.</summary>
    public double CpuLoad, CpuMhz, GpuLoad, DiskBytesPerSecond, DiskRead, DiskWrite, GpuMemory, SensorC;
    public ulong MemoryUsed, MemoryTotal;
}

/// <summary>Live readings twice a second, with the last minute kept for the graphs. Read off the UI thread, delivered on it.</summary>
public sealed partial class LiveMonitor
{
    [LibraryImport("pfbench")] private static partial nint pf_monitor_open();
    [LibraryImport("pfbench")] private static partial int pf_monitor_read(nint monitor, out Reading reading);

    [LibraryImport("pfbench")] private static partial int pf_monitor_cores(nint monitor, [Out] double[] loads, [Out] double[] mhz, int capacity);

    /// <summary>Six minutes at two readings a second. The small graphs show the last <see cref="Minute"/>.</summary>
    public const int Kept = 720, Minute = 120;
    readonly Queue<Reading> history = new();
    readonly DispatcherQueue ui = DispatcherQueue.GetForCurrentThread();
    volatile bool paused;

    public event Action? Changed;

    public LiveMonitor()
    {
        new Thread(Loop) { IsBackground = true, Name = "pf-monitor", Priority = ThreadPriority.BelowNormal }.Start();
    }

    public IReadOnlyCollection<Reading> History => history;
    public Reading? Latest { get; private set; }

    readonly List<Queue<double>> coreHistory = [];
    /// <summary>The last minute of each processor's load, and its speed right now in MHz. Only filled while <see cref="WatchCores"/> is on.</summary>
    public IReadOnlyList<IReadOnlyCollection<double>> CoreLoads => coreHistory;
    public IReadOnlyList<double> CoreMhz { get; private set; } = [];
    public bool WatchCores { get; set; }

    /// <summary>Stops the readings while the window is hidden, so the app costs nothing in the background.</summary>
    public bool Paused { get => paused; set => paused = value; }

    /// <summary>Average processor load from the last three seconds, or null before the first readings.</summary>
    public double? RecentLoad
    {
        get
        {
            var recent = history.TakeLast(6).Where(r => r.CpuLoad >= 0).ToList();
            return recent.Count == 0 ? null : recent.Average(r => r.CpuLoad);
        }
    }

    /// <summary>Average speed over the last ten seconds, or null when Windows won't say.</summary>
    public double? RecentMhz
    {
        get
        {
            Reading[] recent;
            lock (history) recent = [.. history.TakeLast(20).Where(r => r.CpuMhz > 0)];
            return recent.Length == 0 ? null : Math.Round(recent.Average(r => r.CpuMhz));
        }
    }

    void Loop()
    {
        double[] loads = new double[1024], mhz = new double[1024];
        var monitor = pf_monitor_open();
        if (monitor == 0) return;
        while (true)
        {
            Thread.Sleep(500);
            if (paused || pf_monitor_read(monitor, out var reading) == 0) continue;
            var cores = WatchCores ? pf_monitor_cores(monitor, loads, mhz, loads.Length) : 0;
            double[] nowLoads = loads[..cores], nowMhz = mhz[..cores];
            ui.TryEnqueue(() =>
            {
                Latest = reading;
                lock (history)
                {
                    history.Enqueue(reading);
                    while (history.Count > Kept) history.Dequeue();
                }
                if (nowLoads.Length > 0)
                {
                    while (coreHistory.Count < nowLoads.Length) coreHistory.Add(new());
                    for (var i = 0; i < nowLoads.Length; i++)
                    {
                        coreHistory[i].Enqueue(nowLoads[i]);
                        while (coreHistory[i].Count > Minute) coreHistory[i].Dequeue();
                    }
                    CoreMhz = nowMhz;
                }
                Changed?.Invoke();
            });
        }
    }
}
