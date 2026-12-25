namespace PFLabs.Core;

public enum Kind { Bench, Volume, Throttle, Display, Keyboard, Sound }

/// <summary>One line in "Recent runs".</summary>
public sealed record HistoryLine(Guid Id, Kind Kind, DateTimeOffset At, string Test, string Result, double? ChangePercent, string Power);

public static class History
{
    public static IReadOnlyList<HistoryLine> Lines(RunStore store)
    {
        static string Power(bool? pluggedIn) => pluggedIn == false ? "Battery" : "Plugged in";
        var lines = new List<HistoryLine>();
        lines.AddRange(store.Runs.Select(r => new HistoryLine(r.Id, Kind.Bench, r.At, "PF Bench", $"{Wording.Number(r.SingleCore)} / {Wording.Number(r.MultiCore)}", Wording.ChangePercent(r.SingleCore, store.Before(r)?.SingleCore), Power(r.Conditions.PluggedIn))));
        lines.AddRange(store.Volumes.Select(v => new HistoryLine(v.Id, Kind.Volume, v.At, v.Level is null ? "PF Volume" : $"PF Volume, {v.Level.ToLowerInvariant()}",
            v.IsBenchmark ? Wording.Number(v.Score) : $"{v.Stability * 100:0}% stable",
            v.IsBenchmark ? Wording.ChangePercent(v.Score, store.Volumes.FirstOrDefault(x => x.At < v.At && x.IsBenchmark)?.Score) : null, Power(v.PluggedIn))));
        lines.AddRange(store.Throttles.Select(t => new HistoryLine(t.Id, Kind.Throttle, t.At, "Throttle test", $"{t.Kept * 100:0}% kept", null, Power(t.PluggedIn))));
        lines.AddRange(store.Checks.Select(c => c.Kind switch
        {
            HandsOnCheck.Keyboard => new HistoryLine(c.Id, Kind.Keyboard, c.At, "Keyboard", c.Clean ? "Every key works" : c.Detail, null, ""),
            HandsOnCheck.Sound => new HistoryLine(c.Id, Kind.Sound, c.At, "Speakers", c.Clean ? "No faults" : c.Detail, null, ""),
            _ => new HistoryLine(c.Id, Kind.Display, c.At, "Display test", c.Clean ? "No faults" : c.Detail, null, ""),
        }));
        return [.. lines.OrderByDescending(l => l.At)];
    }
}
