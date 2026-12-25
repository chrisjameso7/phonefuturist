using Microsoft.UI.Dispatching;
using PFLabs.Core;

namespace PFLabs.Services;

/// <summary>The one PF Bench run that can be going at a time. Lives outside the pages, so you can leave and come back.</summary>
public sealed class BenchSession(RunStore store)
{
    readonly DispatcherQueue ui = DispatcherQueue.GetForCurrentThread();
    CancellationTokenSource? stop;

    public bool Running => stop is not null;
    public bool Stopping => stop?.IsCancellationRequested == true;
    public Progress Now { get; private set; }
    /// <summary>Why the last run didn't finish, if it didn't.</summary>
    public string? Failure { get; private set; }

    public event Action? Changed;
    public event Action<BenchRun>? Finished;

    public void Stop()
    {
        stop?.Cancel();
        Changed?.Invoke();
    }

    public async void Start()
    {
        if (Running) return;
        var cancel = stop = new CancellationTokenSource();
        Failure = null;
        Now = new Progress(Stage.SingleCore, 0);
        Changed?.Invoke();

        var clocks = new List<double>();
        void Sample() { if (App.Monitor.Latest is { CpuMhz: > 0 } r) clocks.Add(Math.Round(r.CpuMhz)); }
        App.Monitor.Changed += Sample;
        ThisPc.StayAwake(true);
        try
        {
            // Three quiet seconds first, to see what other apps are using before the test adds its own load.
            await Task.Delay(3000, cancel.Token);
            var conditions = ThisPc.Conditions(App.Monitor.RecentLoad is { } load ? Math.Round(load, 1) : null);
            clocks.Clear();
            var started = DateTimeOffset.Now;
            var runner = new BenchRunner(new NativeEngine(App.Options.DataFolder, App.Options.AllowSoftwareGraphics));
            var m = await Task.Run(() => runner.Run(p => ui.TryEnqueue(() => { Now = p; Changed?.Invoke(); }), cancel.Token));
            var after = ThisPc.Conditions(null);
            var run = new BenchRun
            {
                Id = Guid.NewGuid(), At = DateTimeOffset.Now, Device = ThisPc.Name, Processor = ThisPc.Processor,
                SingleCore = m.SingleCore, MultiCore = m.MultiCore,
                Graphics = m.Graphics.Gflops is { } g ? BenchScoring.Graphics(g) : null,
                Memory = BenchScoring.Memory(m.MemoryGbps),
                Storage = m.Storage is { } s ? BenchScoring.Storage(s.ReadMbps, s.WriteMbps, s.Iops) : null,
                WorkloadMs = m.WorkloadMs, Real = m.Real, Threads = m.Threads, Scaling = m.Scaling, Spread = m.Spread,
                Gflops = m.Graphics.Gflops, GraphicsName = m.Graphics.Name, GraphicsSkipped = m.Graphics.Skipped,
                MemoryGbps = m.MemoryGbps, LatencyNs = m.LatencyNs,
                StorageReadMbps = m.Storage?.ReadMbps, StorageWriteMbps = m.Storage?.WriteMbps, StorageIops = m.Storage?.Iops, StorageSkipped = m.StorageSkipped,
                // Unplugged or saving battery at either end means it was that way for part of the run.
                Conditions = conditions with { PluggedIn = conditions.PluggedIn is null ? null : conditions.PluggedIn.Value && after.PluggedIn != false, BatterySaver = conditions.BatterySaver || after.BatterySaver },
                DurationS = (DateTimeOffset.Now - started).TotalSeconds, ClockMhz = [.. clocks],
            };
            store.Add(run);
            stop = null;
            Changed?.Invoke();
            Finished?.Invoke(run);
        }
        catch (OperationCanceledException) { }
        catch (Exception e) when (e is InvalidRunException or IOException or UnauthorizedAccessException or DllNotFoundException) { Failure = e is DllNotFoundException ? "Part of PF Labs is missing. Install it again." : e.Message; }
        finally
        {
            App.Monitor.Changed -= Sample;
            ThisPc.StayAwake(false);
            if (stop is not null) { stop = null; Changed?.Invoke(); }
        }
    }
}
