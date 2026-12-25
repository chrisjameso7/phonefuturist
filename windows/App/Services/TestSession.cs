using Microsoft.UI.Dispatching;
using PFLabs.Core;

namespace PFLabs.Services;

/// <summary>The one test that can be going at a time. Lives outside the pages, so you can leave and come back.</summary>
public sealed class TestSession(RunStore store)
{
    readonly DispatcherQueue ui = DispatcherQueue.GetForCurrentThread();
    CancellationTokenSource? stop;

    /// <summary>What's running, or null.</summary>
    public Kind? Active { get; private set; }
    public bool Busy => Active is not null;
    public bool Stopping => stop?.IsCancellationRequested == true;
    public double Overall { get; private set; }
    public Stage Stage { get; private set; }
    /// <summary>Why the last test didn't finish, and which one it was.</summary>
    public (Kind Kind, string Why)? Failure { get; private set; }

    public int ThrottleMinutes { get; private set; }
    public IReadOnlyList<ThrottleSample> ThrottleSamples { get; private set; } = [];
    /// <summary>Seconds of rest left before the last burst, while cooling down.</summary>
    public int? RestLeft { get; private set; }

    public string Title => Active switch { Kind.Volume => "PF Volume", Kind.Throttle => "Throttle test", _ => "PF Bench" };

    public event Action? Changed;
    public event Action<Kind, Guid, string>? Finished;

    public void Stop()
    {
        stop?.Cancel();
        Changed?.Invoke();
    }

    CancellationTokenSource? Begin(Kind kind)
    {
        if (Busy) return null;
        Active = kind;
        Overall = 0;
        Stage = Stage.SingleCore;
        Failure = null;
        RestLeft = null;
        ThrottleSamples = [];
        stop = new CancellationTokenSource();
        ThisPc.StayAwake(true);
        Changed?.Invoke();
        return stop;
    }

    void End(Action? save = null)
    {
        ThisPc.StayAwake(false);
        Active = null;
        stop = null;
        save?.Invoke();
        Changed?.Invoke();
    }

    void OnUi(Action what) => ui.TryEnqueue(() => { what(); Changed?.Invoke(); });

    static string Explain(Exception e) => e is DllNotFoundException or FileNotFoundException ? "Part of PF Labs is missing. Install it again." : e.Message;
    static bool Expected(Exception e) => e is InvalidRunException or IOException or UnauthorizedAccessException or DllNotFoundException;
    static NativeEngine Engine() => new(App.Options.DataFolder, App.Options.AllowSoftwareGraphics);

    public async void StartBench()
    {
        if (Begin(Kind.Bench) is not { } cancel) return;
        var clocks = new List<double>();
        void Sample() { if (App.Monitor.Latest is { CpuMhz: > 0 } r) clocks.Add(Math.Round(r.CpuMhz)); }
        App.Monitor.Changed += Sample;
        try
        {
            // Three quiet seconds first, to see what other apps are using before the test adds its own load.
            await Task.Delay(3000, cancel.Token);
            var conditions = ThisPc.Conditions(App.Monitor.RecentLoad is { } load ? Math.Round(load, 1) : null);
            clocks.Clear();
            var started = DateTimeOffset.Now;
            var runner = new BenchRunner(Engine());
            var m = await Task.Run(() => runner.Run(p => OnUi(() => (Stage, Overall) = (p.Stage, p.Overall)), cancel.Token));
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
            End(() => store.Add(run));
            Finished?.Invoke(Kind.Bench, run.Id, $"{Wording.Number(run.SingleCore)} single-core, {Wording.Number(run.MultiCore)} multi-core. {Wording.SinceLast(run.SingleCore, store.Before(run)?.SingleCore)}.");
        }
        catch (OperationCanceledException) { End(); }
        catch (Exception e) when (Expected(e)) { Failure = (Kind.Bench, Explain(e)); End(); }
        finally { App.Monitor.Changed -= Sample; }
    }

    public async void StartThrottle(int minutes)
    {
        if (Begin(Kind.Throttle) is not { } cancel) return;
        ThrottleMinutes = minutes;
        var plugged = ThisPc.Conditions(null).PluggedIn;
        try
        {
            var runner = new ThrottleRunner(Engine(), () => App.Monitor.RecentMhz, (s, token) => token.WaitHandle.WaitOne(s * 1000));
            // The rest and last burst are a fixed two minutes and ten seconds on top.
            double total = minutes * 60 + ThrottleRunner.RestSeconds + 10;
            var (samples, recovered) = await Task.Run(() => runner.Run(minutes,
                list => OnUi(() => (ThrottleSamples, Overall) = (list, list.Count * 10 / total)),
                left => OnUi(() => (RestLeft, Overall) = (left, (minutes * 60 + ThrottleRunner.RestSeconds - left) / total)), cancel.Token));
            if (samples.Count < 3) { End(); return; }
            if (plugged == true && ThisPc.Conditions(null).PluggedIn == false) plugged = false;
            var run = new ThrottleRun(Guid.NewGuid(), DateTimeOffset.Now, minutes, samples, recovered, plugged);
            End(() => store.Add(run));
            Finished?.Invoke(Kind.Throttle, run.Id, $"Kept {run.Kept * 100:0}% of its speed over {Wording.Duration(samples[^1].Second)}.");
        }
        catch (Exception e) when (Expected(e)) { Failure = (Kind.Throttle, Explain(e)); End(); }
    }

    // PF Volume draws on its own page, so the page runs it and reports here.

    public CancellationToken? BeginVolume() => Begin(Kind.Volume)?.Token;

    public void VolumeProgress(double overall)
    {
        Overall = overall;
        Changed?.Invoke();
    }

    public void EndVolume(VolumeRun? run, string? failure = null)
    {
        if (failure is not null) Failure = (Kind.Volume, failure);
        End(run is null ? null : () => store.Add(run));
        if (run is not null) Finished?.Invoke(Kind.Volume, run.Id, run.IsBenchmark ? $"Score {Wording.Number(run.Score)}, {run.Stability * 100:0}% stable." : $"{run.Stability * 100:0}% stable over {Wording.Duration(run.Fps.Count)}.");
    }
}
