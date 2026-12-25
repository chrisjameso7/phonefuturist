using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;

namespace PFLabs.Controls;

static class Styles
{
    public static Style Of(string key) => (Style)Application.Current.Resources[key];
    public static TextBlock Text(string text, string style = "PfText") => new() { Text = text, Style = Of(style) };
}

/// <summary>Rows of "name … value" with a thin line above each. Rows without a value are left out.</summary>
public sealed partial class Facts : UserControl
{
    readonly StackPanel rows = new();
    readonly List<(string Name, TextBlock Value)> shown = [];

    public Facts() => Content = rows;

    /// <summary>A line above the first row too, for lists under a heading.</summary>
    public bool LineOnTop { get; set; }

    public void Show(params (string Name, string? Value)[] facts)
    {
        var wanted = facts.Where(f => !string.IsNullOrEmpty(f.Value)).ToList();
        // Live readings change twice a second: when the names are the same, only the values are swapped.
        if (wanted.Select(w => w.Name).SequenceEqual(shown.Select(s => s.Name)))
        {
            for (var i = 0; i < wanted.Count; i++) if (shown[i].Value.Text != wanted[i].Value) shown[i].Value.Text = wanted[i].Value!;
            return;
        }
        rows.Children.Clear();
        shown.Clear();
        foreach (var (name, value) in wanted)
        {
            var row = new Grid { ColumnSpacing = 12, Padding = new Thickness(0, 7, 0, 8) };
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            row.ColumnDefinitions.Add(new ColumnDefinition());
            var text = Styles.Text(value!);
            (text.TextWrapping, text.TextAlignment) = (TextWrapping.Wrap, TextAlignment.Right);
            Grid.SetColumn(text, 1);
            row.Children.Add(Styles.Text(name, "PfQuiet"));
            row.Children.Add(text);
            rows.Children.Add(new Border { Style = shown.Count > 0 || LineOnTop ? Styles.Of("PfRule") : null, Child = row });
            shown.Add((name, text));
        }
    }
}

/// <summary>A card of big numbers side by side, each with a label above and a note below.</summary>
public sealed partial class Stats : UserControl
{
    readonly Grid cells = new();
    readonly List<(TextBlock Label, TextBlock Number, TextBlock Note)> shown = [];

    public Stats() => Content = new Border { Style = Styles.Of("PfCardStyle"), Child = cells };

    public void Show(params (string Label, string Number, string Note)[] stats)
    {
        if (shown.Count != stats.Length)
        {
            cells.Children.Clear();
            cells.ColumnDefinitions.Clear();
            shown.Clear();
            for (var i = 0; i < stats.Length; i++)
            {
                cells.ColumnDefinitions.Add(new ColumnDefinition());
                var number = Styles.Text("", "PfNumber");
                number.TextTrimming = TextTrimming.CharacterEllipsis;
                var cell = (Label: Styles.Text("", "PfSmall"), Number: number, Note: Styles.Text("", "PfSmall"));
                var stack = new StackPanel { Padding = new Thickness(20, 15, 12, 15), Children = { cell.Label, cell.Number, cell.Note } };
                var edge = new Border { Child = stack };
                if (i > 0) edge.Style = Styles.Of("PfSideRule");
                Grid.SetColumn(edge, i);
                cells.Children.Add(edge);
                shown.Add(cell);
            }
        }
        for (var i = 0; i < stats.Length; i++) (shown[i].Label.Text, shown[i].Number.Text, shown[i].Note.Text) = stats[i];
    }
}
