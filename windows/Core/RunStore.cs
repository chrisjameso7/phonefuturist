using System.Globalization;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace PFLabs.Core;

/// <summary>A score typed in from another device, usually the user's phone.</summary>
public sealed record OtherDevice(Guid Id, string Name, int SingleCore, int MultiCore);

public sealed record Settings
{
    /// <summary>"system", "light" or "dark".</summary>
    public string Theme { get; init; } = "system";
    public bool SidebarOpen { get; init; } = true;
}

public sealed record SavedData
{
    public int Format { get; init; } = 1;
    public IReadOnlyList<BenchRun> Runs { get; init; } = [];
    public IReadOnlyList<OtherDevice> Devices { get; init; } = [];
    public Settings Settings { get; init; } = new();
}

[JsonSourceGenerationOptions(WriteIndented = true, PropertyNamingPolicy = JsonKnownNamingPolicy.CamelCase, DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull)]
[JsonSerializable(typeof(SavedData))]
internal sealed partial class SavedDataJson : JsonSerializerContext;

/// <summary>Everything the app remembers, in one file on this PC. Newest run first.</summary>
public sealed class RunStore
{
    readonly string path;
    readonly Lock gate = new();
    SavedData data;

    public event Action? Changed;

    public RunStore(string folder)
    {
        Directory.CreateDirectory(folder);
        path = System.IO.Path.Combine(folder, "pf-labs.json");
        data = Load();
    }

    public IReadOnlyList<BenchRun> Runs => data.Runs;
    public IReadOnlyList<OtherDevice> Devices => data.Devices;
    public Settings Settings => data.Settings;
    public BenchRun? Latest => data.Runs.Count > 0 ? data.Runs[0] : null;

    public BenchRun? Find(Guid id) => data.Runs.FirstOrDefault(r => r.Id == id);

    /// <summary>The run made just before this one, for "change since last run".</summary>
    public BenchRun? Before(BenchRun run)
    {
        var earlier = data.Runs.Where(r => r.At < run.At && r.Version == run.Version && r.Platform == run.Platform).ToList();
        // A battery run would make the next one look like a huge gain, so clean runs come first.
        return earlier.FirstOrDefault(r => r.Counts) ?? earlier.FirstOrDefault();
    }

    public void Add(BenchRun run) => Update(d => d with { Runs = [.. d.Runs.Append(run).OrderByDescending(r => r.At)] });
    public void Delete(Guid id) => Update(d => d with { Runs = [.. d.Runs.Where(r => r.Id != id)] });
    public void DeleteAllRuns() => Update(d => d with { Runs = [] });
    public void Add(OtherDevice device) => Update(d => d with { Devices = [.. d.Devices, device] });
    public void DeleteDevice(Guid id) => Update(d => d with { Devices = [.. d.Devices.Where(x => x.Id != id)] });
    public void Change(Func<Settings, Settings> change) => Update(d => d with { Settings = change(d.Settings) });

    void Update(Func<SavedData, SavedData> change)
    {
        lock (gate)
        {
            data = change(data);
            // Write beside the file, then swap, so a crash can't leave half a file behind.
            var temporary = path + ".tmp";
            File.WriteAllText(temporary, JsonSerializer.Serialize(data, SavedDataJson.Default.SavedData));
            File.Move(temporary, path, overwrite: true);
        }
        Changed?.Invoke();
    }

    SavedData Load()
    {
        if (!File.Exists(path)) return new SavedData();
        try
        {
            return JsonSerializer.Deserialize(File.ReadAllText(path), SavedDataJson.Default.SavedData) ?? new SavedData();
        }
        catch (JsonException)
        {
            // Keep the damaged file for a look later instead of writing over it.
            File.Move(path, path + ".damaged", overwrite: true);
            return new SavedData();
        }
    }

    public static string Csv(IEnumerable<BenchRun> runs)
    {
        var text = new StringBuilder("date,device,processor,single_core,multi_core,graphics,memory,storage,real_single,real_multi,counts,plugged_in,power_mode,other_apps_percent,duration_s,version\r\n");
        foreach (var r in runs)
            text.AppendJoin(',', new object?[]
            {
                r.At.ToString("yyyy-MM-ddTHH:mm:sszzz", CultureInfo.InvariantCulture), r.Device, r.Processor, r.SingleCore, r.MultiCore, r.Graphics, r.Memory, r.Storage, r.RealSingle, r.RealMulti,
                r.Counts ? "yes" : "no", r.Conditions.PluggedIn switch { true => "yes", false => "no", null => "no battery" }, r.Conditions.PowerMode,
                r.Conditions.OtherAppsPercent?.ToString("0.#", CultureInfo.InvariantCulture), r.DurationS.ToString("0.#", CultureInfo.InvariantCulture), r.Version + "/" + r.Platform,
            }.Select(Cell)).Append("\r\n");
        return text.ToString();
    }

    static string Cell(object? value)
    {
        var s = Convert.ToString(value, CultureInfo.InvariantCulture) ?? "";
        // A leading = + - @ would run as a formula in Excel.
        if (value is string && s.Length > 0 && "=+-@".Contains(s[0])) s = "'" + s;
        return s.AsSpan().IndexOfAny("\",\r\n") >= 0 ? "\"" + s.Replace("\"", "\"\"") + "\"" : s;
    }
}
