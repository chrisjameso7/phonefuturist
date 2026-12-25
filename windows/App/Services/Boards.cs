using PFLabs.Core;

namespace PFLabs.Services;

/// <summary>Fetches the phone leaderboard. The only thing this app ever asks the internet for, and only when a page needs it.</summary>
public static class Boards
{
    static readonly HttpClient http = new() { Timeout = TimeSpan.FromSeconds(15), MaxResponseContentBufferSize = 4 << 20 };
    static (IReadOnlyList<BoardPhone> Phones, DateTimeOffset At)? kept;

    /// <summary>Null when the site can't be reached.</summary>
    public static async Task<IReadOnlyList<BoardPhone>?> Phones()
    {
        if (kept is { } k && DateTimeOffset.Now - k.At < TimeSpan.FromMinutes(5)) return k.Phones;
        try
        {
            var phones = Board.Read(await http.GetStringAsync(Board.Address));
            kept = (phones, DateTimeOffset.Now);
            return phones;
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException or System.Text.Json.JsonException) { return null; }
    }
}
