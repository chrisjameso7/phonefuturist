using System.Text.Json.Serialization;

namespace PFLabs.Core;

/// <summary>One real-world test: its score on one core, on every core, and the time for one.</summary>
public sealed record RealScore(string Id, int Single, int Multi, double Ms);

/// <summary>One finished PF Bench run, as saved on the PC.</summary>
public sealed record BenchRun : IRecord
{
    public required Guid Id { get; init; }
    public required DateTimeOffset At { get; init; }
    public string Version { get; init; } = BenchScoring.Version;
    public string Platform { get; init; } = BenchScoring.Platform;
    public required string Device { get; init; }
    public string? Processor { get; init; }

    public required int SingleCore { get; init; }
    public required int MultiCore { get; init; }
    public int? Graphics { get; init; }
    public int? Memory { get; init; }
    public int? Storage { get; init; }

    public required IReadOnlyList<double> WorkloadMs { get; init; }
    public IReadOnlyList<RealScore> Real { get; init; } = [];
    public required int Threads { get; init; }
    public double Scaling { get; init; }
    /// <summary>How far apart the single-core runs were, as a fraction. Above 0.15 the run doesn't count.</summary>
    public double Spread { get; init; }

    public double? Gflops { get; init; }
    public string? GraphicsName { get; init; }
    public string? GraphicsSkipped { get; init; }
    public double MemoryGbps { get; init; }
    public double LatencyNs { get; init; }
    public double? StorageReadMbps { get; init; }
    public double? StorageWriteMbps { get; init; }
    public double? StorageIops { get; init; }
    public string? StorageSkipped { get; init; }

    public required RunConditions Conditions { get; init; }
    public double DurationS { get; init; }
    /// <summary>Processor speed in MHz, sampled twice a second through the run.</summary>
    public IReadOnlyList<double> ClockMhz { get; init; } = [];

    [JsonIgnore] public int? RealSingle => Real.Count == 0 ? null : BenchScoring.GeometricMean(Real.Select(r => (double)r.Single));
    [JsonIgnore] public int? RealMulti => Real.Count == 0 ? null : BenchScoring.GeometricMean(Real.Select(r => (double)r.Multi));
    [JsonIgnore] public IReadOnlyList<string> Problems => RunRules.Problems(this);
    [JsonIgnore] public bool Counts => Problems.Count == 0;

    public int WorkloadScore(int index) => BenchScoring.WorkloadScore(index, WorkloadMs[index]);
}

public sealed record RunConditions
{
    /// <summary>Null on a PC with no battery.</summary>
    public bool? PluggedIn { get; init; }
    public bool BatterySaver { get; init; }
    public string? PowerMode { get; init; }
    /// <summary>What other apps used of the processor just before the run, in percent.</summary>
    public double? OtherAppsPercent { get; init; }
}

/// <summary>
/// What makes a run count on a PC. Phones are the other way round on power: a charging phone heats up,
/// but a laptop on battery slows itself down, so PCs have to be plugged in.
/// </summary>
public static class RunRules
{
    public const double MaxOtherApps = 15;
    public const double MaxSpread = 0.15;

    public static IReadOnlyList<string> Problems(BenchRun run)
    {
        var found = new List<string>(Before(run.Conditions));
        if (run.Spread > MaxSpread) found.Add("The speed jumped around too much between runs");
        return found;
    }

    /// <summary>The checks that can be made before starting.</summary>
    public static IReadOnlyList<string> Before(RunConditions now)
    {
        var list = new List<string>();
        if (now.PluggedIn == false) list.Add("The PC was on battery");
        if (now.BatterySaver) list.Add("Battery saver was on");
        if (now.OtherAppsPercent > MaxOtherApps) list.Add("Other apps were using the processor");
        return list;
    }
}
