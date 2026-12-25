using System.Globalization;
using PFLabs.Core;

namespace PFLabs.Core.Tests;

/// <summary>The first five repeat the phone app's BenchScoringTest, so the two can't drift apart unnoticed.</summary>
public class BenchScoringTests
{
    [Fact] public void ReferenceTimesScoreOneThousand() => Assert.Equal(1000, BenchScoring.SingleCore([.. BenchScoring.Workloads.Select(w => w.ReferenceMs)]));
    [Fact] public void TwiceAsFastScoresDouble() => Assert.Equal(2000, BenchScoring.SingleCore([.. BenchScoring.Workloads.Select(w => w.ReferenceMs / 2)]));
    [Fact] public void MultiCoreIsSingleTimesScaling() => Assert.Equal(3300, BenchScoring.MultiCore(1000, 3.3));
    [Fact] public void MissingPartsAreLeftOutNotZero() => Assert.Equal(1587, BenchScoring.GeometricMean([1000, 4000, 1000]));
    [Fact] public void ReferencePartsScoreOneThousand()
    {
        Assert.Equal(1000, BenchScoring.Memory(10));
        Assert.Equal(1000, BenchScoring.Graphics(100));
        Assert.Equal(1000, BenchScoring.Storage(1500, 1000, 20000));
    }

    [Fact] public void WorkloadsMatchThePhoneApp()
    {
        var folder = AppContext.BaseDirectory;
        while (!Directory.Exists(Path.Combine(folder, "android"))) folder = Path.GetDirectoryName(folder) ?? throw new DirectoryNotFoundException("android/");
        var kotlin = File.ReadAllText(Path.Combine(folder, "android/shared/src/commonMain/kotlin/com/phonefuturist/labs/shared/BenchScoring.kt"));
        Assert.Contains($"id = \"{BenchScoring.Version}\"", kotlin);
        foreach (var w in BenchScoring.Workloads)
            Assert.Matches($"Workload\\(\"{w.Id}\", \"{w.Label}\", \"[^\"]+\", {w.ReferenceMs.ToString("0.0", CultureInfo.InvariantCulture)}\\)", kotlin);
        foreach (var line in new[] { "MEMORY_REFERENCE_GBPS = 10.0", "GPU_POINTS_PER_GFLOPS = 10.0", "STORAGE_READ_REFERENCE_MBPS = 1500.0", "STORAGE_WRITE_REFERENCE_MBPS = 1000.0", "STORAGE_IOPS_REFERENCE = 20000.0" })
            Assert.Contains(line, kotlin);
        var real = File.ReadAllText(Path.Combine(folder, "android/app/src/main/java/com/phonefuturist/labs/bench/FullBench.kt"));
        foreach (var w in BenchScoring.RealWork) Assert.Contains($"\"{w.Id}\" to {w.ReferenceMs.ToString("0.0", CultureInfo.InvariantCulture)}", real);
        Assert.Contains("2000.0 * referenceMs", real);
    }
}

sealed class FakeEngine : IEngine
{
    public double Clock;
    public Queue<double> SuiteFactors = new();
    public bool WrongChecksum, WrongReal, NoGraphics;
    public double SecondPass = 1;
    public List<int> PinnedTo = [];
    int allCorePasses;

    // Two slow cores first, then two fast ones with two threads each; processor 4 is the quickest.
    public IReadOnlyList<Cpu> Cpus = [new(0, 0, 0), new(1, 0, 1), new(2, 1, 2), new(3, 1, 2), new(4, 1, 3), new(5, 1, 3)];

    public void Prepare() { }
    public IReadOnlyList<Cpu> Topology() => Cpus;
    public T Pinned<T>(int cpu, Func<T> work) { PinnedTo.Add(cpu); return work(); }
    public double[]? Suite()
    {
        Clock += 700;
        if (WrongChecksum) return null;
        // The warm-up takes three suites; factors apply to the runs after it.
        var f = Clock > 2100 && SuiteFactors.TryDequeue(out var x) ? x : 1;
        return [.. BenchScoring.Workloads.Select(w => w.ReferenceMs / 2 * f)];
    }
    public double[]? Throughput(IReadOnlyList<int> cpus, double durationMs)
    {
        if (cpus.Count > 1) { allCorePasses++; return [.. cpus.Select(_ => 5.0 * (allCorePasses == 2 ? SecondPass : 1))]; }
        return [cpus[0] == 4 ? 10.0 : 9.0];
    }
    public GraphicsResult Graphics() => NoGraphics ? new(null, null, "No graphics processor found") : new(200, "Test GPU", null);
    public double MemoryBandwidth() => 20;
    public double MemoryLatency() => 90;
    public (StorageResult?, string?) Storage() => (new StorageResult(1000, 1500, 20000), null);
    public double? Real(int test, int threads) => WrongReal ? null : BenchScoring.RealWork[test].ReferenceMs * (threads == 1 ? 1 : 2);
}

public class BenchRunnerTests
{
    static (BenchRunner, FakeEngine) Make() { var e = new FakeEngine(); return (new BenchRunner(e, () => e.Clock), e); }

    [Fact] public void UsesTheFastestCoreAndEveryProcessor()
    {
        var (runner, engine) = Make();
        var r = runner.Run(_ => { }, default);
        Assert.All(engine.PinnedTo, cpu => Assert.Equal(4, cpu));
        Assert.Equal(2000, r.SingleCore);
        Assert.Equal(6, r.Threads);
        Assert.Equal(3.0, r.Scaling, 6);
        Assert.Equal(6000, r.MultiCore);
    }

    [Fact] public void RealWorkIsScoredPerCopy()
    {
        var (runner, _) = Make();
        var real = runner.Run(_ => { }, default).Real;
        Assert.Equal(["physics", "text", "wiki", "map"], real.Select(r => r.Id));
        // Six copies in twice the time of one is three times the work.
        Assert.All(real, r => Assert.Equal((2000, 6000), (r.Single, r.Multi)));
    }

    [Fact] public void AWrongRealWorkChecksumThrowsTheRunAway()
    {
        var (runner, engine) = Make();
        engine.WrongReal = true;
        Assert.Throws<InvalidRunException>(() => runner.Run(_ => { }, default));
    }

    [Fact] public void OneSlowRunDoesNotSetTheScore()
    {
        var (runner, engine) = Make();
        engine.SuiteFactors = new([1.3, 1.0, 1.0]);
        var r = runner.Run(_ => { }, default);
        Assert.Equal(2000, r.SingleCore);
        Assert.True(r.Spread > 0.15);
    }

    [Fact] public void UnevenAllCorePassesAreFlagged()
    {
        var (runner, engine) = Make();
        engine.SecondPass = 0.7;
        Assert.True(runner.Run(_ => { }, default).Spread > RunRules.MaxSpread);
    }

    [Fact] public void AWrongChecksumThrowsTheRunAway()
    {
        var (runner, engine) = Make();
        engine.WrongChecksum = true;
        Assert.Throws<InvalidRunException>(() => runner.Run(_ => { }, default));
    }

    [Fact] public void MissingGraphicsIsSkippedWithAReason()
    {
        var (runner, engine) = Make();
        engine.NoGraphics = true;
        var r = runner.Run(_ => { }, default);
        Assert.Null(r.Graphics.Gflops);
        Assert.Equal("No graphics processor found", r.Graphics.Skipped);
    }

    [Fact] public void StoppingEndsTheRun()
    {
        var (runner, _) = Make();
        using var stop = new CancellationTokenSource();
        Assert.Throws<OperationCanceledException>(() => runner.Run(p => { if (p.Stage == Stage.MultiCore) stop.Cancel(); }, stop.Token));
    }

    [Fact] public void ProgressOnlyGoesForward()
    {
        var (runner, _) = Make();
        var seen = new List<double>();
        runner.Run(p => seen.Add(p.Overall), default);
        Assert.Equal(seen.Order(), seen);
        Assert.Equal(1, seen[^1]);
    }
}

public class RunStoreTests : IDisposable
{
    readonly string folder = Directory.CreateTempSubdirectory("pf").FullName;
    public void Dispose() => Directory.Delete(folder, true);

    internal static BenchRun Run(int single, DateTimeOffset at) => new()
    {
        Id = Guid.NewGuid(), At = at, Device = "HP EliteBook", SingleCore = single, MultiCore = single * 4, WorkloadMs = [70, 77.5, 90, 87.5, 70], Threads = 8,
        Conditions = new() { PluggedIn = true, OtherAppsPercent = 3 },
    };

    [Fact] public void RunsSurviveARestartNewestFirst()
    {
        var store = new RunStore(folder);
        store.Add(Run(2000, DateTimeOffset.UtcNow));
        store.Add(Run(1900, DateTimeOffset.UtcNow.AddDays(-1)));
        store.Change(s => s with { Theme = "dark" });
        var again = new RunStore(folder);
        Assert.Equal([2000, 1900], again.Runs.Select(r => r.SingleCore));
        Assert.Equal(1900, again.Before(again.Latest!)!.SingleCore);
        Assert.Equal("dark", again.Settings.Theme);
        Assert.Equal(2000, again.Latest!.WorkloadScore(0));
    }

    [Fact] public void ChangesSkipRunsThatDidNotCount()
    {
        var store = new RunStore(folder);
        var now = DateTimeOffset.UtcNow;
        var battery = Run(1500, now.AddDays(-1));
        store.Add(Run(2000, now.AddDays(-2)));
        store.Add(battery with { Conditions = battery.Conditions with { PluggedIn = false } });
        store.Add(Run(2100, now));
        Assert.Equal(2000, store.Before(store.Latest!)!.SingleCore);
    }

    [Fact] public void AFileFromAnOlderVersionStillOpens()
    {
        var run = "{\"id\":\"00000000-0000-0000-0000-000000000001\",\"at\":\"2026-12-25T12:00:00Z\",\"device\":\"PC\",\"singleCore\":2000,\"multiCore\":8000,\"workloadMs\":[70,70,70,70,70],\"threads\":8,\"conditions\":{\"batterySaver\":false}}";
        File.WriteAllText(Path.Combine(folder, "pf-labs.json"), "{\"runs\":[" + run + "],\"settings\":{\"theme\":\"dark\"}}");
        var store = new RunStore(folder);
        Assert.Empty(store.Passports);
        Assert.Empty(store.Volumes);
        Assert.True(store.Settings.Notify);
        Assert.Empty(store.Latest!.Real);
        Assert.Null(store.Latest.RealSingle);
        Assert.Equal(BenchScoring.Version, store.Latest.Version);
    }

    [Fact] public void ADamagedFileIsKeptAside()
    {
        File.WriteAllText(Path.Combine(folder, "pf-labs.json"), "{ not json");
        Assert.Empty(new RunStore(folder).Runs);
        Assert.True(File.Exists(Path.Combine(folder, "pf-labs.json.damaged")));
    }

    [Fact] public void CsvQuotesNamesAndStopsFormulas()
    {
        var csv = RunStore.Csv([Run(2000, DateTimeOffset.UtcNow) with { Device = "=A1", Processor = "One, two" }]);
        Assert.Contains("'=A1,\"One, two\",2000,8000", csv);
    }
}

public class OtherTestsTests
{
    static readonly DateTimeOffset Now = new(2026, 12, 25, 12, 0, 0, TimeSpan.Zero);

    [Fact] public void VolumeScoresTheMiddleSecond()
    {
        var run = new VolumeRun(Guid.NewGuid(), Now, null, 60, 4, 1280, 720, "Test GPU", [.. Enumerable.Repeat(30.0, 40), .. Enumerable.Repeat(24.0, 20)], true);
        Assert.Equal(1200, run.Score);
        Assert.Equal(0.8, run.Stability, 6);
        Assert.Equal(24, run.LowFps);
    }

    [Fact] public void ThrottleMeasuresWhatIsKeptAndWhatComesBack()
    {
        var engine = new SlowingEngine([10, 10, 9.5, 8, 7, 7, 9]);
        var rests = 0;
        var (samples, recovered) = new ThrottleRunner(engine, () => 3000, (_, _) => rests++).Run(1, _ => { }, _ => { }, default);
        var run = new ThrottleRun(Guid.NewGuid(), Now, 1, samples, recovered, true);
        Assert.Equal(6, samples.Count);
        Assert.Equal(0.7, run.Kept, 6);
        Assert.Equal(40, run.SlowedAt);
        Assert.Equal(0.9, recovered!.Value, 6);
        Assert.Equal(ThrottleRunner.RestSeconds, rests);
    }

    [Fact] public void StoppingTheThrottleTestKeepsWhatWasMeasured()
    {
        using var stop = new CancellationTokenSource();
        var (samples, recovered) = new ThrottleRunner(new SlowingEngine([10, 9, 8, 7]), () => null, (_, _) => { }).Run(5, s => { if (s.Count == 3) stop.Cancel(); }, _ => { }, stop.Token);
        Assert.Equal(3, samples.Count);
        Assert.Null(recovered);
    }

    sealed class SlowingEngine(double[] rates) : IEngine
    {
        int at;
        public void Prepare() { }
        public IReadOnlyList<Cpu> Topology() => [new(0, 0, 0)];
        public T Pinned<T>(int cpu, Func<T> work) => work();
        public double[]? Suite() => null;
        public double[]? Throughput(IReadOnlyList<int> cpus, double durationMs) => [rates[at++]];
        public GraphicsResult Graphics() => default;
        public double MemoryBandwidth() => 0;
        public double MemoryLatency() => 0;
        public (StorageResult?, string?) Storage() => default;
        public double? Real(int test, int threads) => null;
    }

    static PassportFacts Facts => new() { Device = "HP <EliteBook>", Windows = "Windows 11", HasBattery = true, DesignMwh = 50_000, FullMwh = 35_000, MemoryGb = 32, DriveGb = 512, FreeGb = 200, SecureBoot = true };

    [Fact] public void PassportFlagsAWornBatteryAndListsWhatIsUntested()
    {
        var report = Passport.Write(Facts, Now);
        var battery = report.Checks.First(c => c.Id == "battery");
        Assert.Equal((CheckStatus.Warn, "70%"), (battery.Status, battery.Value));
        Assert.Equal(1, report.Warnings);
        Assert.Equal(["bench", "throttle", "display", "keyboard", "sound"], report.Checks.Where(c => c.Status == CheckStatus.Todo).Select(c => c.Id));
    }

    [Fact] public void PassportIgnoresOldTestsAndDesktopsHaveNoBatteryLine()
    {
        var old = RunStoreTests.Run(2000, Now.AddDays(-60));
        var report = Passport.Write(Facts with { HasBattery = false, Bench = old }, Now);
        Assert.DoesNotContain(report.Checks, c => c.Id == "battery");
        Assert.Equal(CheckStatus.Todo, report.Checks.First(c => c.Id == "bench").Status);
    }

    [Fact] public void PassportPageEscapesNames() => Assert.Contains("HP &lt;EliteBook&gt;", Passport.Html(Passport.Write(Facts, Now)));

    [Fact] public void MemorySticksAreReadFromSmbios()
    {
        var stick = new byte[0x22];
        stick[0] = 17; stick[1] = 0x22; stick[0x0C] = 0x00; stick[0x0D] = 0x40;  // 16384 MB
        stick[0x12] = 0x1A; stick[0x15] = 0x80; stick[0x16] = 0x0C; stick[0x17] = 2; stick[0x20] = 0x80; stick[0x21] = 0x0C;  // DDR4, 3200
        byte[] text = [.. "Slot 1\0Samsung\0\0"u8];
        var empty = (byte[])stick.Clone();
        empty[0x0D] = 0;
        var (modules, slots) = MemoryModules.Parse([.. new byte[8], .. stick, .. text, .. empty, .. text, 127, 4, 0, 0, 0, 0]);
        Assert.Equal(2, slots);
        Assert.Equal([new MemoryModule(16384, 3200, "DDR4", "Samsung")], modules);
        Assert.Equal("1 × 16 GB DDR4 at 3200 MT/s", MemoryModules.Describe(modules));
    }

    [Fact] public void TheLeftToneIsSilentOnTheRight()
    {
        var wav = Tone.Wav("left");
        Assert.Equal(44 + 72000 * 4, wav.Length);
        short At(int offset) => BitConverter.ToInt16(wav, offset);
        var frames = Enumerable.Range(0, 72000).Select(i => (Left: At(44 + i * 4), Right: At(46 + i * 4))).ToList();
        Assert.True(frames.Max(f => f.Left) > 8000);
        Assert.All(frames, f => Assert.Equal(0, f.Right));
    }

    [Fact] public void TheBoardIsOnlyUsedWhenItSharesOurScale()
    {
        const string rows = "[{\"device_label\":\"Slow\",\"chip\":null,\"runs\":2,\"single_core\":700,\"multi_core\":1700,\"gpu\":null},{\"device_label\":\"Fast\",\"chip\":\"X\",\"runs\":1,\"single_core\":2000,\"multi_core\":7000}]";
        Assert.Equal(["Fast", "Slow"], Board.Read($"{{\"version\":\"{BenchScoring.Version}\",\"results\":{rows}}}").Select(p => p.Name));
        Assert.Empty(Board.Read($"{{\"version\":\"pf-bench-native-9\",\"results\":{rows}}}"));
    }

    [Fact] public void HistoryMixesEveryTestNewestFirst()
    {
        var folder = Directory.CreateTempSubdirectory("pf").FullName;
        try
        {
            var store = new RunStore(folder);
            store.Add(RunStoreTests.Run(2000, Now.AddHours(-3)));
            store.Add(new VolumeRun(Guid.NewGuid(), Now.AddHours(-1), null, 60, 1, 1280, 720, "GPU", [50, 50], true));
            store.Add(new HandsOnCheck(Guid.NewGuid(), Now.AddHours(-2), HandsOnCheck.Display, true, "No faults"));
            Assert.Equal([Kind.Volume, Kind.Display, Kind.Bench], History.Lines(new RunStore(folder)).Select(l => l.Kind));
            store.Delete(store.Checks[0].Id);
            Assert.Equal(2, History.Lines(store).Count);
        }
        finally { Directory.Delete(folder, true); }
    }
}

public class RuleAndWordingTests
{
    [Fact] public void PluggedInRunsCountAndBatteryRunsDoNot()
    {
        var run = RunStoreTests.Run(2000, DateTimeOffset.UtcNow);
        Assert.True(run.Counts);
        Assert.False((run with { Conditions = run.Conditions with { PluggedIn = false } }).Counts);
        Assert.True((run with { Conditions = run.Conditions with { PluggedIn = null } }).Counts);
        Assert.False((run with { Conditions = run.Conditions with { OtherAppsPercent = 40 } }).Counts);
        Assert.False((run with { Spread = 0.2 }).Counts);
    }

    [Theory]
    [InlineData("HP", "HP EliteBook 840 G5", "SBKPF", null, "HP EliteBook 840 G5")]
    [InlineData("HP", "HP EliteBook 840 14 inch G10 Notebook PC", null, null, "HP EliteBook 840 14 inch G10")]
    [InlineData("LENOVO", "20XW0026US", "ThinkPad X1 Carbon Gen 9", null, "ThinkPad X1 Carbon Gen 9")]
    [InlineData("Dell Inc.", "XPS 13 9310", null, null, "Dell XPS 13 9310")]
    [InlineData("ASUS", "System Product Name", "System Version", "PRIME B650M-A", "PC with PRIME B650M-A")]
    [InlineData(null, null, null, null, "This PC")]
    public void PcNamesReadLikeNames(string? maker, string? product, string? version, string? board, string expected) => Assert.Equal(expected, Wording.PcName(maker, product, version, board));

    [Theory]
    [InlineData("Intel(R) Core(TM) i5-8350U CPU @ 1.70GHz", "Intel Core i5-8350U")]
    [InlineData("AMD Ryzen 7 7840U w/ Radeon 780M Graphics", "AMD Ryzen 7 7840U w/ Radeon 780M Graphics")]
    [InlineData("AMD Ryzen 9 7950X 16-Core Processor            ", "AMD Ryzen 9 7950X")]
    public void ProcessorNamesAreTidied(string raw, string expected) => Assert.Equal(expected, Wording.ProcessorName(raw));

    [Fact] public void ChangesReadNaturally()
    {
        CultureInfo.CurrentCulture = CultureInfo.InvariantCulture;
        Assert.Equal("Up 0.6% on last run", Wording.SinceLast(2184, 2170));
        Assert.Equal("First run", Wording.SinceLast(2184, null));
        Assert.Equal("1 min 48 s", Wording.Duration(108));
        Assert.Equal("15 min", Wording.Duration(900));
    }
}
