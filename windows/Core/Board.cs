using System.Text.Json;
using System.Text.Json.Serialization;

namespace PFLabs.Core;

/// <summary>One phone model on phonefuturist.com's PF Bench board: medians over everyone's runs.</summary>
public sealed record BoardPhone(
    [property: JsonPropertyName("device_label")] string Name, [property: JsonPropertyName("chip")] string? Chip, [property: JsonPropertyName("runs")] int Runs,
    [property: JsonPropertyName("single_core")] int SingleCore, [property: JsonPropertyName("multi_core")] int MultiCore);

public sealed record BoardReply([property: JsonPropertyName("version")] string? Version, [property: JsonPropertyName("results")] IReadOnlyList<BoardPhone>? Results);

[JsonSerializable(typeof(BoardReply))]
internal sealed partial class BoardJson : JsonSerializerContext;

public static class Board
{
    public const string Address = "https://phonefuturist.com/api/labs/app-results?form=phone";

    /// <summary>The phones, fastest first. Empty when the site scores with a different version, because those numbers wouldn't compare.</summary>
    public static IReadOnlyList<BoardPhone> Read(string json)
    {
        var reply = JsonSerializer.Deserialize(json, BoardJson.Default.BoardReply);
        return reply?.Version != BenchScoring.Version || reply.Results is null ? [] : [.. reply.Results.Where(p => p is { SingleCore: > 0, MultiCore: > 0 } && !string.IsNullOrWhiteSpace(p.Name)).OrderByDescending(p => p.SingleCore)];
    }
}
