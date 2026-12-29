using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Core;
using PFLabs.Services;
using Windows.UI.Text;

namespace PFLabs.Pages;

public sealed class BoardRow
{
    public required string Place { get; init; }
    public required string Name { get; init; }
    public required string About { get; init; }
    public required string OneCore { get; init; }
    public required string EveryCore { get; init; }
    public double Share { get; init; }
    public bool Mine { get; init; }
    public FontWeight Weight => Mine ? FontWeights.SemiBold : FontWeights.Normal;
}

public sealed partial class LeaderboardPage : Page
{
    public LeaderboardPage()
    {
        InitializeComponent();
        Loaded += async (_, _) => await Load();
    }

    async void OnRetry(object sender, RoutedEventArgs e) => await Load();

    async Task Load()
    {
        Say("Loading the phones", false);
        var phones = await Boards.Phones();
        var mine = App.Store.Runs.Where(r => r.Counts).MaxBy(r => r.SingleCore) ?? App.Store.Latest;
        var rows = (phones ?? []).Select(p => (p.Name, About: string.Join(", ", new[] { p.Chip, p.Runs == 1 ? "1 run" : $"{p.Runs} runs" }.Where(s => !string.IsNullOrEmpty(s))), p.SingleCore, p.MultiCore, Mine: false)).ToList();
        if (mine is not null) rows.Add((mine.Device, mine.Counts ? "This PC, your best run" : "This PC, but this run doesn't count. Plug in, close other apps and run it again", mine.SingleCore, mine.MultiCore, true));
        var top = Math.Max(1, rows.Select(r => r.SingleCore).DefaultIfEmpty(1).Max());
        // A run that doesn't count is shown where it would land, but it doesn't take a place from a phone.
        var place = 0;
        Rows.ItemsSource = rows.OrderByDescending(r => r.SingleCore).Select(r => new BoardRow { Place = r.Mine && !mine!.Counts ? "–" : $"{++place}", Name = r.Name, About = r.About, OneCore = Wording.Number(r.SingleCore), EveryCore = Wording.Number(r.MultiCore), Share = r.SingleCore / (double)top, Mine = r.Mine }).ToList();
        if (phones is null) Say("phonefuturist.com can't be reached right now. Check your connection.", true);
        else if (phones.Count == 0) Say("No phones on the board yet. Run PF Bench in PF Labs on your phone and yours could be the first.", false);
        else Message.Visibility = Visibility.Collapsed;
    }

    void Say(string text, bool retry)
    {
        MessageText.Text = text;
        Message.Visibility = Visibility.Visible;
        Retry.Visibility = retry ? Visibility.Visible : Visibility.Collapsed;
    }
}
