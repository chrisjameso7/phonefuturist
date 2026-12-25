namespace PFLabs.Core;

public readonly record struct Cpu(int Id, int EfficiencyClass, int Core);
public readonly record struct GraphicsResult(double? Gflops, string? Name, string? Skipped);
public readonly record struct StorageResult(double WriteMbps, double ReadMbps, double Iops);

/// <summary>The native engine, behind an interface so the run logic can be tested without a benchmark.</summary>
public interface IEngine
{
    void Prepare();
    IReadOnlyList<Cpu> Topology();
    /// <summary>Runs the work on a thread pinned to one processor.</summary>
    T Pinned<T>(int cpu, Func<T> work);
    /// <summary>Five times in ms, or null when a checksum was wrong.</summary>
    double[]? Suite();
    /// <summary>Suites a second for each processor, or null when a checksum was wrong.</summary>
    double[]? Throughput(IReadOnlyList<int> cpus, double durationMs);
    GraphicsResult Graphics();
    double MemoryBandwidth();
    double MemoryLatency();
    /// <summary>The result, or null and why not.</summary>
    (StorageResult? Result, string? Skipped) Storage();
    /// <summary>Wall time in ms for <paramref name="threads"/> copies of a real-world test, or null when a checksum was wrong.</summary>
    double? Real(int test, int threads);
}

public enum Stage { SingleCore, MultiCore, Graphics, Memory, Storage, RealWork }

public readonly record struct Progress(Stage Stage, double Overall);

public sealed class InvalidRunException(string message) : Exception(message);

/// <summary>Runs PF Bench from start to finish, following the phone app's BenchRunner.kt step by step.</summary>
public sealed class BenchRunner(IEngine engine, Func<double>? clockMs = null)
{
    readonly Func<double> now = clockMs ?? (() => System.Diagnostics.Stopwatch.GetTimestamp() * 1000.0 / System.Diagnostics.Stopwatch.Frequency);

    const string WrongCpu = "A processor result failed its check, so this run was thrown away";

    public sealed record Measured(
        int SingleCore, int MultiCore, double Scaling, double Spread, IReadOnlyList<double> WorkloadMs, int Threads,
        GraphicsResult Graphics, double MemoryGbps, double LatencyNs, StorageResult? Storage, string? StorageSkipped, IReadOnlyList<RealScore> Real);

    /// <summary>Where the real-world work starts on the progress bar.</summary>
    const double CoreShare = 0.7;

    public Measured Run(Action<Progress> send, CancellationToken cancel)
    {
        void report(Progress p) => send(p with { Overall = p.Overall * CoreShare });
        engine.Prepare();
        var cpus = engine.Topology();
        if (cpus.Count == 0) throw new InvalidRunException("Windows didn't list any processors");

        // 1. Single-core, pinned to the fastest core. Windows ranks core types, and the quick pass below
        //    finds the best core within the top type, because two "equal" cores rarely are.
        report(new(Stage.SingleCore, 0));
        cancel.ThrowIfCancellationRequested();
        var fastest = FastestCpu(cpus);
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.SingleCore, 0.06));
        var runs = engine.Pinned(fastest, () =>
        {
            var warmUntil = now() + 1500;
            do { _ = engine.Suite() ?? throw new InvalidRunException(WrongCpu); } while (now() < warmUntil);
            // Repeat until two runs agree within 2% (three to six runs), so a hiccup can't set the score.
            var list = new List<double[]>();
            while (list.Count < 6)
            {
                cancel.ThrowIfCancellationRequested();
                list.Add(engine.Suite() ?? throw new InvalidRunException(WrongCpu));
                report(new(Stage.SingleCore, 0.06 + 0.04 * list.Count));
                if (list.Count < 3) continue;
                var sorted = list.Select(r => r.Sum()).Order().ToList();
                if ((sorted[1] - sorted[0]) / sorted[0] <= 0.02) break;
            }
            return list;
        });
        // Per workload: the middle of the two fastest runs, less optimistic than the single best.
        var ms = Enumerable.Range(0, BenchScoring.Workloads.Count).Select(i => runs.Select(r => r[i]).Order().Take(2).Average()).ToList();
        var totals = runs.Select(r => r.Sum()).ToList();
        var spread = (totals.Max() - totals.Min()) / totals.Min();
        var single = BenchScoring.SingleCore(ms);

        // 2. Multi-core: one fast core before and after two passes on every processor at once.
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.MultiCore, 0.32));
        var all = cpus.Select(c => c.Id).Order().ToList();
        double One() => engine.Throughput([fastest], 2000)?[0] ?? throw new InvalidRunException(WrongCpu);
        var before = One();
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.MultiCore, 0.40));
        var a = engine.Throughput(all, 3500) ?? throw new InvalidRunException(WrongCpu);
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.MultiCore, 0.50));
        var b = engine.Throughput(all, 3500) ?? throw new InvalidRunException(WrongCpu);
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.MultiCore, 0.60));
        var one = Math.Max(before, One());
        if (one <= 0) throw new InvalidRunException(WrongCpu);
        double sumA = a.Sum(), sumB = b.Sum();
        if (Math.Abs(sumA - sumB) / Math.Max(sumA, sumB) > RunRules.MaxSpread) spread = Math.Max(spread, RunRules.MaxSpread + 0.01);
        var scaling = Math.Max(sumA, sumB) / one;

        // 3. Graphics: two timed runs, the better counts.
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.Graphics, 0.68));
        var first = engine.Graphics();
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.Graphics, 0.78));
        var graphics = first.Gflops is null ? first : engine.Graphics() is { Gflops: { } g } second && g > first.Gflops ? second : first;

        // 4. Memory, 5. Storage.
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.Memory, 0.88));
        var bandwidth = engine.MemoryBandwidth();
        var latency = engine.MemoryLatency();
        cancel.ThrowIfCancellationRequested();
        report(new(Stage.Storage, 0.93));
        var (storage, skipped) = engine.Storage();

        // 6. Real-world work, last so its heat can't touch the scores above.
        var real = new List<RealScore>();
        for (var t = 0; t < BenchScoring.RealWork.Count; t++)
        {
            cancel.ThrowIfCancellationRequested();
            send(new(Stage.RealWork, CoreShare + (1 - CoreShare) * t / BenchScoring.RealWork.Count));
            // As on the phone: a warm-up, then the average of two, or the middle of five for the short search test.
            var times = engine.Pinned(fastest, () =>
            {
                double Once() => engine.Real(t, 1) ?? throw new InvalidRunException(WrongCpu);
                _ = Once();
                return Enumerable.Range(0, BenchScoring.RealWork[t].Id == "wiki" ? 5 : 2).Select(_ => Once()).Order().ToList();
            });
            var oneCore = times.Count == 5 ? times[2] : times.Average();
            cancel.ThrowIfCancellationRequested();
            var together = engine.Real(t, all.Count) ?? throw new InvalidRunException(WrongCpu);
            real.Add(new RealScore(BenchScoring.RealWork[t].Id, BenchScoring.RealScore(t, oneCore), BenchScoring.RealScore(t, together / all.Count), oneCore));
        }
        send(new(Stage.RealWork, 1));

        return new Measured(single, BenchScoring.MultiCore(single, scaling), scaling, spread, ms, all.Count, graphics, bandwidth, latency, storage, skipped, real);
    }

    int FastestCpu(IReadOnlyList<Cpu> cpus)
    {
        var top = cpus.Max(c => c.EfficiencyClass);
        // One processor per physical core; on a big desktop, sampling 16 cores is plenty.
        var candidates = cpus.Where(c => c.EfficiencyClass == top).GroupBy(c => c.Core).Select(g => g.Min(c => c.Id)).Take(16).ToList();
        if (candidates.Count == 1) return candidates[0];
        // The first pass wakes the processor up, so the first core isn't judged cold.
        _ = engine.Throughput([candidates[0]], 200);
        return candidates.MaxBy(id => engine.Throughput([id], 150)?[0] ?? 0);
    }
}
