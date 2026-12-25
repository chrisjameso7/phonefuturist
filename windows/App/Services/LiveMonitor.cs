using System.Runtime.InteropServices;
using Microsoft.UI.Dispatching;

namespace PFLabs.Services;

[StructLayout(LayoutKind.Sequential)]
public struct Reading
{
    /// <summary>Negative when Windows won't say.</summary>
    public double CpuLoad, CpuMhz, GpuLoad, DiskBytesPerSecond;
    public ulong MemoryUsed, MemoryTotal;
}

/// <summary>Live readings twice a second, with the last minute kept for the graphs. Read off the UI thread, delivered on it.</summary>
public sealed partial class LiveMonitor
{
    [LibraryImport("pfbench")] private static partial nint pf_monitor_open();
    [LibraryImport("pfbench")] private static partial int pf_monitor_read(nint monitor, out Reading reading);

    public const int Kept = 120;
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

    void Loop()
    {
        var monitor = pf_monitor_open();
        if (monitor == 0) return;
        while (true)
        {
            Thread.Sleep(500);
            if (paused || pf_monitor_read(monitor, out var reading) == 0) continue;
            ui.TryEnqueue(() =>
            {
                Latest = reading;
                history.Enqueue(reading);
                while (history.Count > Kept) history.Dequeue();
                Changed?.Invoke();
            });
        }
    }
}
