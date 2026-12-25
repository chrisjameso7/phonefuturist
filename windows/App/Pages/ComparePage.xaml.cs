using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs.Pages;

public sealed class CompareRow
{
    public required string Name { get; init; }
    public int? A { get; init; }
    public int? B { get; init; }
    double Top => Math.Max(1, Math.Max(A ?? 0, B ?? 0));
    public string LeftText => Wording.Number(A);
    public string RightText => Wording.Number(B);
    public double LeftShare => (A ?? 0) / Top;
    public double RightShare => (B ?? 0) / Top;
    public bool LeftWins => A > B;
    public bool RightWins => B > A;
    static string Note(int? winner, int? loser) => winner > loser && loser > 0 ? winner >= loser * 1.95 ? $"{winner.Value / (double)loser.Value:0.0}× as fast" : $"{Wording.Signed((winner.Value - loser.Value) * 100.0 / loser.Value)}" : "";
    public string LeftNote => Note(A, B);
    public string RightNote => Note(B, A);
}

public sealed partial class ComparePage : Page
{
    /// <summary>Something with PF Bench scores: a run, a device typed in, or a phone from the board.</summary>
    sealed record Choice(string Key, string Name, int SingleCore, int MultiCore, BenchRun? Run)
    {
        public override string ToString() => Name;
    }

    bool filling;

    public ComparePage()
    {
        InitializeComponent();
        Loaded += async (_, _) =>
        {
            App.Store.Changed += Refill;
            Fill([]);
            // The board only adds choices, so the page works without it.
            if (await Boards.Phones() is { Count: > 0 } phones) Fill(phones);
        };
        Unloaded += (_, _) => App.Store.Changed -= Refill;
    }

    IReadOnlyList<BoardPhone> board = [];
    void Refill() => Fill(board);

    void Fill(IReadOnlyList<BoardPhone> phones)
    {
        board = phones;
        var choices = App.Store.Runs.Select(r => new Choice($"run {r.Id}", $"This PC, {Wording.When(r.At, DateTimeOffset.Now)}{(r.Counts ? "" : ", doesn't count")}", r.SingleCore, r.MultiCore, r))
            .Concat(App.Store.Devices.Select(d => new Choice($"device {d.Id}", d.Name, d.SingleCore, d.MultiCore, null)))
            .Concat(phones.Select(p => new Choice($"phone {p.Name}", p.Name, p.SingleCore, p.MultiCore, null))).ToList();
        string? a = (Left.SelectedItem as Choice)?.Key, b = (Right.SelectedItem as Choice)?.Key;
        filling = true;
        Left.ItemsSource = choices;
        Right.ItemsSource = choices;
        Left.SelectedItem = choices.FirstOrDefault(c => c.Key == a) ?? choices.FirstOrDefault();
        Right.SelectedItem = choices.FirstOrDefault(c => c.Key == b) ?? choices.FirstOrDefault(c => c.Run is null) ?? choices.Skip(1).FirstOrDefault();
        filling = false;
        Show();
    }

    void OnPick(object sender, SelectionChangedEventArgs e) { if (!filling) Show(); }

    void Show()
    {
        if (Left.SelectedItem is not Choice a || Right.SelectedItem is not Choice b)
        {
            Rows.ItemsSource = null;
            Message.Text = App.Store.Runs.Count == 0 ? "Run PF Bench first, then come back to compare it." : "Run PF Bench again, or add your phone's scores, to have two things to compare.";
            return;
        }
        var rows = new List<CompareRow> { new() { Name = "Single-core", A = a.SingleCore, B = b.SingleCore }, new() { Name = "Multi-core", A = a.MultiCore, B = b.MultiCore } };
        if (a.Run is { } x && b.Run is { } y)
        {
            rows.Add(new() { Name = "Graphics", A = x.Graphics, B = y.Graphics });
            rows.Add(new() { Name = "Memory", A = x.Memory, B = y.Memory });
            rows.Add(new() { Name = "Storage", A = x.Storage, B = y.Storage });
            rows.AddRange(BenchScoring.Workloads.Select((w, i) => new CompareRow { Name = w.Label, A = x.WorkloadScore(i), B = y.WorkloadScore(i) }));
            rows.AddRange(BenchScoring.RealWork.Where(w => x.Real.Any(r => r.Id == w.Id) && y.Real.Any(r => r.Id == w.Id)).Select(w => new CompareRow { Name = w.Label, A = x.Real.First(r => r.Id == w.Id).Multi, B = y.Real.First(r => r.Id == w.Id).Multi }));
        }
        Rows.ItemsSource = rows;
        Message.Text = a.Run is null || b.Run is null ? "Phones share the single-core and multi-core tests with PCs, so those two are what can be compared fairly." : "";
    }

    async void OnAdd(object sender, RoutedEventArgs e) { if (await Dialogs.AddDevice(XamlRoot, ActualTheme) is { } device) App.Store.Add(device); }
}
