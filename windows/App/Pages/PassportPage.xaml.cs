using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Navigation;
using PFLabs.Controls;
using PFLabs.Core;
using PFLabs.Services;

namespace PFLabs.Pages;

public sealed partial class PassportPage : Page
{
    PassportReport? shown;

    public PassportPage() => InitializeComponent();

    protected override void OnNavigatedTo(NavigationEventArgs e) => Show(App.Store.Passports.FirstOrDefault());

    void Show(PassportReport? report)
    {
        shown = report;
        var any = report is null ? Visibility.Collapsed : Visibility.Visible;
        Numbers.Visibility = ListCard.Visibility = SaveButton.Visibility = DeleteButton.Visibility = any;
        Empty.Visibility = report is null ? Visibility.Visible : Visibility.Collapsed;
        CheckButton.Content = report is null ? "Check this PC" : "Check again";
        EarlierCard.Visibility = App.Store.Passports.Count > 1 ? Visibility.Visible : Visibility.Collapsed;
        About.Text = report is null ? "Battery, speed, cooling, screen, keyboard and security on one page" : $"{report.Device}, checked {Wording.When(report.At, DateTimeOffset.Now)}";
        if (report is null) return;

        int Count(CheckStatus s) => report.Checks.Count(c => c.Status == s);
        var battery = report.Checks.FirstOrDefault(c => c.Id == "battery");
        Numbers.Show(("Battery health", battery is null ? "–" : battery.Status is CheckStatus.Unknown ? "–" : battery.Value, battery is null ? "No battery in this PC" : battery.Status is CheckStatus.Unknown ? battery.Value : "of what it held when new"),
            ("Good", $"{Count(CheckStatus.Ok)}", "checks passed"), ("Look at", $"{report.Warnings}", report.Warnings == 1 ? "thing needs attention" : "things need attention"), ("Not tested", $"{Count(CheckStatus.Todo)}", "tests still to run"));

        List.Children.Clear();
        foreach (var c in report.Checks) List.Children.Add(Row(c, List.Children.Count > 0));

        Earlier.Children.Clear();
        foreach (var old in App.Store.Passports.Where(p => p.Id != report.Id).Take(12))
        {
            var button = new HyperlinkButton { Content = $"{Wording.When(old.At, DateTimeOffset.Now)}: battery {old.Checks.FirstOrDefault(c => c.Id == "battery")?.Value.ToLowerInvariant() ?? "none"}, {old.Warnings} to look at", Padding = new Thickness(0, 4, 0, 4) };
            button.Click += (_, _) => Show(old);
            Earlier.Children.Add(button);
        }
    }

    static Border Row(PassportCheck c, bool rule)
    {
        var grid = new Grid { MinHeight = 52, ColumnSpacing = 16, Padding = new Thickness(0, 8, 0, 8) };
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(170) });
        grid.ColumnDefinitions.Add(new ColumnDefinition());
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        var name = Styles.Text(c.Label, "PfQuiet");
        var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Styles.Text(c.Value) } };
        if (c.Detail.Length > 0) words.Children.Add(Styles.Text(c.Detail, "PfSmall"));
        FrameworkElement end = Styles.Text(c.Status switch { CheckStatus.Ok => "Good", CheckStatus.Warn => "Look at this", CheckStatus.Unknown => "Not reported", _ => "" }, c.Status switch { CheckStatus.Ok => "PfGood", CheckStatus.Warn => "PfWarning", _ => "PfQuiet" });
        if (c.Status == CheckStatus.Todo)
        {
            var go = new Button { Content = "Test it", Height = 32 };
            go.Click += (_, _) => App.Window.Open(c.Id);
            end = go;
        }
        name.VerticalAlignment = end.VerticalAlignment = VerticalAlignment.Center;
        Grid.SetColumn(words, 1);
        Grid.SetColumn(end, 2);
        foreach (var x in new UIElement[] { name, words, end }) grid.Children.Add(x);
        return new Border { Style = rule ? Styles.Of("PfRule") : null, Child = grid };
    }

    void OnCheck(object sender, RoutedEventArgs e) => Check();

    public async void Check()
    {
        CheckButton.IsEnabled = false;
        CheckButton.Content = "Checking";
        var facts = await Task.Run(ThisPc.Facts);
        var report = Passport.Write(facts, DateTimeOffset.Now);
        App.Store.Add(report);
        CheckButton.IsEnabled = true;
        Show(report);
    }

    async void OnSave(object sender, RoutedEventArgs e) { if (shown is not null) await Sharing.Save($"Device Passport {shown.At:yyyy-MM-dd}", "Web page", ".html", Passport.Html(shown)); }
    async void OnDelete(object sender, RoutedEventArgs e) { if (shown is not null && await Dialogs.Delete(XamlRoot, ActualTheme, shown)) Show(App.Store.Passports.FirstOrDefault()); }
}
