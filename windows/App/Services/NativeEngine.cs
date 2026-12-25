using System.Runtime.InteropServices;
using PFLabs.Core;

namespace PFLabs.Services;

/// <summary>pfbench.dll: the phone app's C++ engine plus the Windows-only parts (windows/Engine).</summary>
public sealed partial class NativeEngine(string workFolder, bool allowSoftwareGraphics) : IEngine
{
    const string Dll = "pfbench";

    [LibraryImport(Dll)] private static partial void pf_prepare();
    [LibraryImport(Dll)] private static partial int pf_topology([Out] int[] cpus, [Out] int[] classes, [Out] int[] cores, int capacity);
    [LibraryImport(Dll)] private static partial int pf_pin(int cpu);
    [LibraryImport(Dll)] private static partial int pf_run_suite([Out] double[] ms);
    [LibraryImport(Dll)] private static partial int pf_throughput([In] int[] cpus, int count, double durationMs, [Out] double[] rates);
    [LibraryImport(Dll)] private static partial double pf_memory_bandwidth(int megabytes, int reps);
    [LibraryImport(Dll)] private static partial double pf_memory_latency(int megabytes, int steps);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] private static partial int pf_storage(string path, int megabytes, [Out] double[] result);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf16)] private static partial int pf_gpu(int allowSoftware, double budgetMs, out double gflops, [Out] char[] name, int nameCapacity, [Out] char[] reason, int reasonCapacity);

    [LibraryImport(Dll)] private static unsafe partial double pf_real(int test, byte* data, int length, uint checksum, int threads);

    readonly byte[]?[] data = new byte[]?[BenchScoring.RealWork.Count];
    readonly uint[] checksums = new uint[BenchScoring.RealWork.Count];

    public unsafe double? Real(int test, int threads)
    {
        if (data[test] is null)
        {
            data[test] = BenchScoring.RealWork[test].Id switch
            {
                "wiki" => File.ReadAllBytes(TestData.Path("wiki", "corpus.txt")),
                "map" => File.ReadAllBytes(TestData.Path("map", "toronto.graph")),
                _ => [],
            };
            checksums[test] = BenchScoring.RealWork[test].Id switch { "wiki" => TestData.Wiki.Checksum, "map" => TestData.Map.Checksum, _ => 0 };
        }
        fixed (byte* p = data[test]) return pf_real(test, p, data[test]!.Length, checksums[test], threads) is var ms and > 0 ? ms : null;
    }

    public void Prepare() => pf_prepare();

    public IReadOnlyList<Cpu> Topology()
    {
        const int capacity = 1024;
        int[] cpus = new int[capacity], classes = new int[capacity], cores = new int[capacity];
        var n = pf_topology(cpus, classes, cores, capacity);
        return [.. Enumerable.Range(0, n).Select(i => new Cpu(cpus[i], classes[i], cores[i]))];
    }

    public T Pinned<T>(int cpu, Func<T> work)
    {
        T? result = default;
        Exception? error = null;
        var thread = new Thread(() =>
        {
            pf_pin(cpu);
            try { result = work(); } catch (Exception e) { error = e; }
        })
        { Name = "pf-bench", Priority = ThreadPriority.AboveNormal };
        thread.Start();
        thread.Join();
        if (error is not null) System.Runtime.ExceptionServices.ExceptionDispatchInfo.Throw(error);
        return result!;
    }

    public double[]? Suite()
    {
        var ms = new double[5];
        return pf_run_suite(ms) != 0 ? ms : null;
    }

    public double[]? Throughput(IReadOnlyList<int> cpus, double durationMs)
    {
        var rates = new double[cpus.Count];
        return pf_throughput([.. cpus], cpus.Count, durationMs, rates) != 0 ? rates : null;
    }

    public GraphicsResult Graphics()
    {
        char[] name = new char[128], reason = new char[256];
        var ok = pf_gpu(allowSoftwareGraphics ? 1 : 0, 2500, out var gflops, name, name.Length, reason, reason.Length) != 0;
        var label = Text(name);
        return new(ok ? gflops : null, label.Length > 0 ? label : null, ok ? null : Text(reason));
    }

    static string Text(char[] buffer) => new string(buffer, 0, Array.IndexOf(buffer, '\0') is var end and >= 0 ? end : buffer.Length).Trim();

    public double MemoryBandwidth() => pf_memory_bandwidth(64, 8);
    public double MemoryLatency() => pf_memory_latency(64, 4_000_000);

    public (StorageResult?, string?) Storage()
    {
        try
        {
            Directory.CreateDirectory(workFolder);
            if (new DriveInfo(Path.GetPathRoot(Path.GetFullPath(workFolder))!).AvailableFreeSpace < 1_000_000_000) return (null, "Needs 1 GB of free space");
        }
        catch (Exception e) when (e is IOException or ArgumentException or UnauthorizedAccessException) { return (null, "Windows blocked the storage test"); }
        var r = new double[4];
        return pf_storage(Path.Combine(workFolder, "pf-bench.tmp"), 256, r) != 0 ? (new StorageResult(r[0], r[1], r[2]), null) : (null, "Windows blocked the storage test");
    }
}
