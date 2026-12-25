using System.Text.Json;
using System.Text.Json.Serialization;

namespace PFLabs.Services;

public sealed record Article(string Title, Uri Url, string Licence, string LicenceUrl);
public sealed record WikiCredits(uint Checksum, IReadOnlyList<Article> Articles);
public sealed record MapCredits(uint Checksum, string Attribution, string Licence, string LicenceUrl, string CopyrightUrl);

[JsonSourceGenerationOptions(PropertyNamingPolicy = JsonKnownNamingPolicy.CamelCase)]
[JsonSerializable(typeof(WikiCredits))]
[JsonSerializable(typeof(MapCredits))]
internal sealed partial class CreditsJson : JsonSerializerContext;

/// <summary>The real text and map the real-world tests work on, and who made them.</summary>
public static class TestData
{
    public static string Path(string set, string file) => System.IO.Path.Combine(AppContext.BaseDirectory, "Data", set, file);

    static readonly Lazy<WikiCredits> wiki = new(() => JsonSerializer.Deserialize(File.ReadAllText(Path("wiki", "credits.json")), CreditsJson.Default.WikiCredits)!);
    static readonly Lazy<MapCredits> map = new(() => JsonSerializer.Deserialize(File.ReadAllText(Path("map", "credits.json")), CreditsJson.Default.MapCredits)!);

    public static WikiCredits Wiki => wiki.Value;
    public static MapCredits Map => map.Value;
}
