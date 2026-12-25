namespace PFLabs.Core;

public sealed record Workload(string Id, string Label, string Detail, double ReferenceMs);

/// <summary>
/// PF Bench scoring, kept identical to the phone app's BenchScoring.kt so a PC and a phone share one
/// scale. Change both together; BenchScoringTests repeats the phone's test values.
/// </summary>
public static class BenchScoring
{
    /// <summary>The phone's scoring version. Windows runs add their own label because the graphics and storage calls differ.</summary>
    public const string Version = "pf-bench-native-4";
    public const string Platform = "windows-1";

    public static readonly IReadOnlyList<Workload> Workloads =
    [
        new("integer", "Integer", "Hash mixing", 140.0),
        new("float", "Floating point", "Matrix multiply", 155.0),
        new("sort", "Sorting", "Quicksort, 1M integers", 180.0),
        new("compress", "Compression", "LZ77 on 16 MB of text", 175.0),
        new("sieve", "Primes", "Sieve up to 12 million", 140.0),
    ];

    /// <summary>Real-world work. Reference times come from the phone app's FullScoring; 2000 is the reference machine there.</summary>
    public static readonly IReadOnlyList<Workload> RealWork =
    [
        new("physics", "Game physics", "Hundreds of objects colliding", 367.0),
        new("text", "Text and data", "Counting, searching and JSON", 212.0),
        new("wiki", "Wikipedia search", "Finding answers in real articles", 46.0),
        new("map", "Navigation", "Planning routes across Toronto", 400.0),
    ];

    public static int RealScore(int test, double msPerCopy) => Math.Max(1, Round(2000 * RealWork[test].ReferenceMs / Math.Max(msPerCopy, 0.01)));

    const double MemoryReferenceGbps = 10.0;
    const double GpuPointsPerGflops = 10.0;
    const double StorageReadReferenceMbps = 1500.0;
    const double StorageWriteReferenceMbps = 1000.0;
    const double StorageIopsReference = 20000.0;

    // Kotlin's roundToInt rounds halves up; Math.Round alone would round them to even.
    static int Round(double value) => (int)Math.Floor(value + 0.5);

    public static int GeometricMean(IEnumerable<double> values)
    {
        var usable = values.Where(v => double.IsFinite(v) && v > 0).ToList();
        return usable.Count == 0 ? 0 : Round(Math.Exp(usable.Sum(Math.Log) / usable.Count));
    }

    public static int WorkloadScore(int index, double ms) => Math.Max(1, Round(1000 * Workloads[index].ReferenceMs / Math.Max(ms, 0.01)));

    public static int SingleCore(IReadOnlyList<double> ms) => GeometricMean(ms.Select((t, i) => (double)WorkloadScore(i, t)));

    /// <summary>Single-core × how many fast cores' worth of work the whole chip does at once.</summary>
    public static int MultiCore(int singleCore, double scaling) => Math.Max(1, Round(singleCore * scaling));

    public static int Memory(double gbps) => Math.Max(1, Round(1000 * gbps / MemoryReferenceGbps));

    public static int Graphics(double gflops) => Math.Max(1, Round(gflops * GpuPointsPerGflops));

    public static int Storage(double readMbps, double writeMbps, double iops) => GeometricMean(
        [1000 * readMbps / StorageReadReferenceMbps, 1000 * writeMbps / StorageWriteReferenceMbps, 1000 * iops / StorageIopsReference]);
}
