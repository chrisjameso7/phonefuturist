using System.Text.Json.Serialization;

namespace PFLabs.Core;

/// <summary>Anything that shows up in "Recent runs".</summary>
public interface IRecord
{
    Guid Id { get; }
    DateTimeOffset At { get; }
}

// ---- PF Volume

public sealed record VolumeRun(Guid Id, DateTimeOffset At, string? Level, int Seconds, int Passes, int Width, int Height, string Graphics, IReadOnlyList<double> Fps, bool? PluggedIn) : IRecord
{
    /// <summary>Work done each second: frames shown × times the scene was drawn for each.</summary>
    IEnumerable<double> Work => Fps.Select(f => f * Passes);

    /// <summary>Ten times the middle second's work, as on the phone. Only the 60-second benchmark has a score worth comparing.</summary>
    [JsonIgnore] public int Score => Fps.Count == 0 ? 0 : (int)(Work.Order().ElementAt(Fps.Count / 2) * 10);
    [JsonIgnore] public double AverageFps => Fps.Count == 0 ? 0 : Fps.Average();
    [JsonIgnore] public double LowFps => Fps.Count == 0 ? 0 : Fps.Order().ElementAt(Fps.Count / 100);
    [JsonIgnore] public bool IsBenchmark => Level is null;

    /// <summary>The worst ten seconds as a share of the best ten.</summary>
    [JsonIgnore] public double Stability
    {
        get
        {
            var windows = Fps.Chunk(10).Where(w => w.Length == 10).Select(w => w.Average()).ToList();
            return windows.Count < 2 || windows.Max() <= 0 ? 1 : windows.Min() / windows.Max();
        }
    }
}

// ---- Throttle test

/// <param name="Second">When the ten-second window ended.</param>
/// <param name="Rate">Work done, in small suites a second over every core.</param>
public sealed record ThrottleSample(int Second, double Rate, double? Mhz);

public sealed record ThrottleRun(Guid Id, DateTimeOffset At, int Minutes, IReadOnlyList<ThrottleSample> Samples, double? Recovered, bool? PluggedIn) : IRecord
{
    [JsonIgnore] public double Peak => Samples.Count == 0 ? 0 : Samples.Max(s => s.Rate);
    /// <summary>The slowest window as a share of the fastest: 1 means it never slowed down.</summary>
    [JsonIgnore] public double Kept => Peak > 0 ? Samples.Min(s => s.Rate) / Peak : 0;
    [JsonIgnore] public double AtEnd => Peak > 0 ? Samples[^1].Rate / Peak : 0;
    /// <summary>When it first fell below 90% of its best, in seconds.</summary>
    [JsonIgnore] public int? SlowedAt => Samples.FirstOrDefault(s => s.Rate < 0.9 * Peak)?.Second;
}

/// <summary>Every core at full load in ten-second windows, then a rest and one burst to see what comes back. Follows Throttle.kt.</summary>
public sealed class ThrottleRunner(IEngine engine, Func<double?> meanMhz, Action<int, CancellationToken> sleepSeconds)
{
    public const int RestSeconds = 120;

    /// <param name="keep">Cancelling this ends the test but keeps what was measured.</param>
    public (IReadOnlyList<ThrottleSample> Samples, double? Recovered) Run(int minutes, Action<IReadOnlyList<ThrottleSample>> onSample, Action<int> onRest, CancellationToken keep)
    {
        engine.Prepare();
        var cpus = engine.Topology().Select(c => c.Id).Order().ToList();
        var samples = new List<ThrottleSample>();
        double Window() => (engine.Throughput(cpus, 10_000) ?? throw new InvalidRunException("A result failed its check, so the throttle test was stopped")).Sum();
        for (var w = 1; w <= minutes * 6 && !keep.IsCancellationRequested; w++)
        {
            samples.Add(new ThrottleSample(w * 10, Window(), meanMhz()));
            onSample([.. samples]);
        }
        if (samples.Count < 3 || keep.IsCancellationRequested) return (samples, null);
        for (var left = RestSeconds; left > 0; left--)
        {
            if (keep.IsCancellationRequested) return (samples, null);
            onRest(left);
            sleepSeconds(1, keep);
        }
        return keep.IsCancellationRequested ? (samples, null) : (samples, Window() / samples.Max(s => s.Rate));
    }
}

// ---- Display and hands-on checks

public sealed record HandsOnCheck(Guid Id, DateTimeOffset At, string Kind, bool Clean, string Detail) : IRecord
{
    public const string Display = "display", Keyboard = "keyboard", Sound = "sound";
}

// ---- Device Passport

public enum CheckStatus { Ok, Warn, Info, Unknown, Todo }

public sealed record PassportCheck(string Id, string Label, CheckStatus Status, string Value, string Detail = "");

public sealed record PassportReport(Guid Id, DateTimeOffset At, string Device, string? Processor, string Windows, IReadOnlyList<PassportCheck> Checks) : IRecord
{
    [JsonIgnore] public int Warnings => Checks.Count(c => c.Status == CheckStatus.Warn);
}

/// <summary>What the passport looks at, before any judgement. Null means Windows wouldn't say.</summary>
public sealed record PassportFacts
{
    public required string Device { get; init; }
    public string? Processor { get; init; }
    public required string Windows { get; init; }
    public DateOnly? LastUpdate { get; init; }
    public bool? SecureBoot { get; init; }
    public string? Tpm { get; init; }
    public bool HasBattery { get; init; }
    public double? DesignMwh { get; init; }
    public double? FullMwh { get; init; }
    public string? Drive { get; init; }
    public bool? DriveIsSsd { get; init; }
    public double DriveGb { get; init; }
    public double FreeGb { get; init; }
    public int MemoryGb { get; init; }
    public string? Screen { get; init; }
    public HandsOnCheck? DisplayCheck { get; init; }
    public HandsOnCheck? KeyboardCheck { get; init; }
    public HandsOnCheck? SoundCheck { get; init; }
    public BenchRun? Bench { get; init; }
    public BenchRun? BestBench { get; init; }
    public ThrottleRun? Throttle { get; init; }
}

public static class Passport
{
    /// <summary>Tests older than this say little about the PC today.</summary>
    static readonly TimeSpan Fresh = TimeSpan.FromDays(30);

    public static PassportReport Write(PassportFacts f, DateTimeOffset now)
    {
        var c = new List<PassportCheck>();
        T? Recent<T>(T? test) where T : class, IRecord => test is not null && now - test.At < Fresh ? test : null;

        if (f.HasBattery)
        {
            if (f is { DesignMwh: > 0 and { } design, FullMwh: > 0 and { } full })
            {
                var percent = Math.Min(100, full * 100 / design);
                c.Add(new("battery", "Battery health", percent >= 80 ? CheckStatus.Ok : CheckStatus.Warn, $"{percent:0}%", $"Holds {full / 1000:0.0} of its original {design / 1000:0.0} Wh"));
            }
            else c.Add(new("battery", "Battery health", CheckStatus.Unknown, "This PC doesn't report it"));
        }

        var bench = Recent(f.Bench);
        c.Add(bench is null ? new("bench", "Speed", CheckStatus.Todo, "Run PF Bench to include this")
            : f.BestBench is { } best && bench.SingleCore < best.SingleCore * 0.85
                ? new("bench", "Speed", CheckStatus.Warn, Scores(bench), $"Well below this PC's best, {Wording.Number(best.SingleCore)}")
                : new("bench", "Speed", bench.Counts ? CheckStatus.Ok : CheckStatus.Info, Scores(bench), bench.Counts ? "PF Bench, a clean run" : "PF Bench, but the run didn't count"));

        var throttle = Recent(f.Throttle);
        c.Add(throttle is null ? new("throttle", "Cooling", CheckStatus.Todo, "Run the throttle test to include this")
            : new("throttle", "Cooling", throttle.Kept >= 0.7 ? CheckStatus.Ok : CheckStatus.Warn, $"Kept {throttle.Kept * 100:0}% of its speed", $"Over {throttle.Minutes} minutes at full load"));

        foreach (var (check, id, label, todo) in new[] { (f.DisplayCheck, "display", "Screen", "Run the display test to include this"), (f.KeyboardCheck, "keyboard", "Keyboard", "Try the keys to include this"), (f.SoundCheck, "sound", "Speakers", "Play the sounds to include this") })
            c.Add(Recent(check) is { } done ? new(id, label, done.Clean ? CheckStatus.Ok : CheckStatus.Warn, done.Clean ? "No faults found" : "Fault found", done.Detail) : new(id, label, CheckStatus.Todo, todo));

        c.Add(f.LastUpdate is { } updated
            ? (now.Date - updated.ToDateTime(TimeOnly.MinValue)).TotalDays > 90
                ? new("windows", "Windows updates", CheckStatus.Warn, $"Last updated {updated:d MMM yyyy}", f.Windows)
                : new("windows", "Windows updates", CheckStatus.Ok, $"Updated {updated:d MMM yyyy}", f.Windows)
            : new("windows", "Windows", CheckStatus.Info, f.Windows));
        c.Add(f.SecureBoot switch
        {
            true => new("secureboot", "Secure Boot", CheckStatus.Ok, "On"),
            false => new("secureboot", "Secure Boot", CheckStatus.Warn, "Off", "Windows starts without checking its own files"),
            null => new("secureboot", "Secure Boot", CheckStatus.Unknown, "This PC doesn't report it"),
        });
        c.Add(f.Tpm is { } tpm ? new("tpm", "Security chip", CheckStatus.Ok, $"TPM {tpm}") : new("tpm", "Security chip", CheckStatus.Info, "None found", "Windows 11 asks for TPM 2.0"));

        var kind = f.DriveIsSsd switch { true => "SSD", false => "Hard disk", null => null };
        c.Add(new("drive", "Drive", f.DriveGb > 0 && f.FreeGb / f.DriveGb < 0.05 ? CheckStatus.Warn : CheckStatus.Info, $"{f.DriveGb:0} GB, {f.FreeGb:0} GB free", string.Join(", ", new[] { kind, f.Drive }.Where(s => !string.IsNullOrEmpty(s)))));
        c.Add(new("memory", "Memory", CheckStatus.Info, $"{f.MemoryGb} GB"));
        if (f.Screen is { } screen) c.Add(new("screen", "Screen", CheckStatus.Info, screen));
        return new PassportReport(Guid.NewGuid(), now, f.Device, f.Processor, f.Windows, c);
    }

    static string Scores(BenchRun r) => $"{Wording.Number(r.SingleCore)} / {Wording.Number(r.MultiCore)}";

    /// <summary>A page that opens in any browser and prints on one sheet. Everything is escaped, because names come from the PC maker.</summary>
    public static string Html(PassportReport r)
    {
        static string E(string? s) => System.Net.WebUtility.HtmlEncode(s ?? "");
        string Mark(CheckStatus s) => s switch { CheckStatus.Ok => "Good", CheckStatus.Warn => "Look at this", CheckStatus.Todo => "Not tested", CheckStatus.Unknown => "Not reported", _ => "" };
        var rows = string.Concat(r.Checks.Select(c => $"<tr class=\"{c.Status.ToString().ToLowerInvariant()}\"><th scope=\"row\">{E(c.Label)}</th><td>{E(c.Value)}<small>{E(c.Detail)}</small></td><td>{Mark(c.Status)}</td></tr>"));
        return $$"""
            <!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Device Passport, {{E(r.Device)}}</title>
            <style>body{margin:0;background:#f4f4f5;color:#111113;font:15px/1.5 "Segoe UI",system-ui,sans-serif}main{max-width:720px;margin:32px auto;padding:36px 40px;background:#fff;border:1px solid #e1e1e4;border-radius:12px}h1{margin:0;font-size:28px;line-height:1.25}p{margin:4px 0;color:#5f5f66}table{width:100%;border-collapse:collapse;margin:24px 0}th,td{padding:11px 0;border-top:1px solid #e1e1e4;text-align:left;vertical-align:top;font-weight:400}th{width:30%;color:#5f5f66}td:last-child{text-align:right;white-space:nowrap;color:#5f5f66}small{display:block;color:#5f5f66}.ok td:last-child{color:#075bcf}.warn td:last-child{color:#b3261e;font-weight:600}@media print{body{background:#fff}main{margin:0;border:0;padding:0} }</style>
            <main><p>PF Labs Device Passport</p><h1>{{E(r.Device)}}</h1><p>{{E(string.Join(", ", new[] { r.Processor, r.Windows }.Where(s => !string.IsNullOrEmpty(s))))}}</p><p>Checked {{r.At.ToLocalTime():d MMMM yyyy, HH:mm}}</p>
            <table>{{rows}}</table><p>Made on the PC itself with PF Labs. It isn't signed, so if you're buying, run the checks again in front of the seller.</p><p>phonefuturist.com</p></main></html>
            """;
    }
}
