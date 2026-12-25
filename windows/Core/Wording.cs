using System.Globalization;

namespace PFLabs.Core;

/// <summary>Names and phrases shared by the pages.</summary>
public static class Wording
{
    public static string Number(int value) => value.ToString("N0", CultureInfo.CurrentCulture);
    public static string Number(int? value) => value is { } v ? Number(v) : "–";

    public static double? ChangePercent(int now, int? before) => before is > 0 ? (now - before.Value) * 100.0 / before.Value : null;

    public static string Signed(double percent)
    {
        var rounded = Math.Round(percent, 1);
        return rounded.ToString("+0.0;-0.0;0.0", CultureInfo.CurrentCulture) + "%";
    }

    public static string SinceLast(int now, int? before) => ChangePercent(now, before) switch
    {
        null => "First run",
        { } p when Math.Abs(p) < 0.05 => "Same as last run",
        { } p => $"{(p > 0 ? "Up" : "Down")} {Math.Abs(p).ToString("0.0", CultureInfo.CurrentCulture)}% on last run",
    };

    public static string When(DateTimeOffset at, DateTimeOffset now)
    {
        var local = at.ToLocalTime();
        var days = (now.ToLocalTime().Date - local.Date).Days;
        var time = local.ToString("t", CultureInfo.CurrentCulture);
        return days switch
        {
            0 => $"Today, {time}",
            1 => $"Yesterday, {time}",
            _ => local.ToString(local.Year == now.ToLocalTime().Year ? "d MMM" : "d MMM yyyy", CultureInfo.CurrentCulture),
        };
    }

    public static string Duration(double seconds)
    {
        var t = TimeSpan.FromSeconds(Math.Max(0, Math.Round(seconds)));
        return t.TotalMinutes < 1 ? $"{t.Seconds} s" : t.Seconds == 0 ? $"{(int)t.TotalMinutes} min" : $"{(int)t.TotalMinutes} min {t.Seconds} s";
    }

    public static string Bytes(double bytesPerSecond) => bytesPerSecond switch
    {
        >= 1_000_000_000 => $"{bytesPerSecond / 1_000_000_000:0.0} GB/s",
        >= 1_000_000 => $"{bytesPerSecond / 1_000_000:0} MB/s",
        _ => $"{bytesPerSecond / 1_000:0} KB/s",
    };

    /// <summary>
    /// The name a person would use for their PC. Makers fill these fields differently: Lenovo puts the
    /// real name in the version field, and self-built PCs often say "System Product Name".
    /// </summary>
    public static string PcName(string? maker, string? product, string? version, string? board)
    {
        static string? Usable(string? s)
        {
            s = s?.Trim();
            if (string.IsNullOrEmpty(s)) return null;
            string[] blanks = ["system product name", "system version", "to be filled by o.e.m.", "default string", "not applicable", "not available", "none", "n/a", "o.e.m.", "unknown", "invalid"];
            return blanks.Contains(s.ToLowerInvariant()) ? null : s;
        }

        var make = ShortMaker(Usable(maker));
        var name = make == "Lenovo" && Usable(version) is { Length: > 4 } v ? v : Usable(product);
        if (name is null) return Usable(board) is { } b ? $"PC with {b}" : "This PC";
        // "HP EliteBook 840 G8 Notebook PC" says PC twice for no reason.
        foreach (var tail in new[] { " Notebook PC", " Laptop PC", " Desktop PC", " Notebook" })
            if (name.EndsWith(tail, StringComparison.OrdinalIgnoreCase)) name = name[..^tail.Length];
        return make is null || name.StartsWith(make, StringComparison.OrdinalIgnoreCase) || make == "Lenovo" ? name : $"{make} {name}";
    }

    static string? ShortMaker(string? maker)
    {
        if (maker is null) return null;
        (string Starts, string Name)[] known = [("hp", "HP"), ("hewlett", "HP"), ("dell", "Dell"), ("lenovo", "Lenovo"), ("asus", "ASUS"), ("acer", "Acer"), ("micro-star", "MSI"), ("msi", "MSI"), ("microsoft", "Microsoft"), ("samsung", "Samsung"), ("gigabyte", "Gigabyte"), ("razer", "Razer"), ("huawei", "Huawei"), ("lg", "LG")];
        foreach (var k in known) if (maker.StartsWith(k.Starts, StringComparison.OrdinalIgnoreCase)) return k.Name;
        return maker;
    }

    /// <summary>"Intel(R) Core(TM) i5-8350U CPU @ 1.70GHz" becomes "Intel Core i5-8350U".</summary>
    public static string? ProcessorName(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return null;
        var s = raw.Replace("(R)", "").Replace("(TM)", "").Replace("(r)", "").Replace("(tm)", "");
        var at = s.IndexOf('@');
        if (at > 0) s = s[..at];
        s = System.Text.RegularExpressions.Regex.Replace(s, @"\b(CPU|Processor|\d+-Core)\b", " ");
        return System.Text.RegularExpressions.Regex.Replace(s, @"\s+", " ").Trim();
    }

    public static string Summary(BenchRun run) =>
        $"PF Bench on {run.Device}: {Number(run.SingleCore)} single-core, {Number(run.MultiCore)} multi-core" + (run.Graphics is { } g ? $", {Number(g)} graphics" : "") + ". Tested with PF Labs, phonefuturist.com";
}
