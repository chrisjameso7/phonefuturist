using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Services;

namespace PFLabs.Pages;

public sealed partial class SettingsPage : Page
{
    bool ready;

    public SettingsPage()
    {
        InitializeComponent();
        Theme.SelectedItem = Theme.Items.Cast<ComboBoxItem>().First(i => (string)i.Tag == App.Store.Settings.Theme);
        About.Text = $"Version {typeof(App).Assembly.GetName().Version?.ToString(3)}";
        MapCredit.Text = $"{TestData.Map.Attribution}, {TestData.Map.Licence}";
        MapLink.Content = "Map licence";
        MapLink.NavigateUri = new Uri(TestData.Map.CopyrightUrl);
        WikiCredit.Text = $"{TestData.Wiki.Articles.Count} Wikipedia articles, {TestData.Wiki.Articles[0].Licence}, shortened to plain text:";
        foreach (var a in TestData.Wiki.Articles) Articles.Children.Add(new HyperlinkButton { Content = a.Title, NavigateUri = a.Url, Padding = new Thickness(0, 3, 0, 3) });
        Notify.IsOn = App.Store.Settings.Notify;
        ready = true;
        Loaded += (_, _) => { App.Store.Changed += ShowSaved; ShowSaved(); };
        Unloaded += (_, _) => App.Store.Changed -= ShowSaved;
    }

    void ShowSaved()
    {
        var n = PFLabs.Core.History.Lines(App.Store).Count;
        Saved.Text = n switch { 0 => "Nothing saved yet", 1 => "1 result, saved only on this PC", _ => $"{n} results, saved only on this PC" };
        ExportButton.IsEnabled = App.Store.Runs.Count > 0;
        DeleteButton.IsEnabled = !App.Store.Empty;
    }

    void OnTheme(object sender, SelectionChangedEventArgs e)
    {
        if (!ready || Theme.SelectedItem is not ComboBoxItem { Tag: string theme }) return;
        App.Store.Change(s => s with { Theme = theme });
        App.Window.ApplyTheme(theme);
    }

    void OnNotify(object sender, RoutedEventArgs e) { if (ready) App.Store.Change(s => s with { Notify = Notify.IsOn }); }
    async void OnExport(object sender, RoutedEventArgs e) => await Sharing.Export(App.Store.Runs);
    async void OnDelete(object sender, RoutedEventArgs e) => await Dialogs.DeleteEverything(XamlRoot, ActualTheme);
}
