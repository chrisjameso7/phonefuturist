using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Core;

namespace PFLabs.Services;

public static class Dialogs
{
    static ContentDialog Make(XamlRoot root, ElementTheme theme, string title, object content, string yes, string no = "Cancel") => new()
    {
        XamlRoot = root, RequestedTheme = theme, Title = title, Content = content, PrimaryButtonText = yes, CloseButtonText = no, DefaultButton = ContentDialogButton.Primary,
    };

    public static async Task<OtherDevice?> AddDevice(XamlRoot root, ElementTheme theme)
    {
        var name = new TextBox { Header = "Name", PlaceholderText = "My phone", MaxLength = 40 };
        NumberBox Score(string header) => new() { Header = header, Minimum = 1, Maximum = 1_000_000, SpinButtonPlacementMode = NumberBoxSpinButtonPlacementMode.Hidden };
        NumberBox single = Score("Single-core"), multi = Score("Multi-core");
        var form = new StackPanel { Spacing = 14, MinWidth = 320 };
        foreach (var x in new UIElement[] { name, single, multi }) form.Children.Add(x);
        var dialog = Make(root, theme, "Add a device", form, "Add");
        void Check() => dialog.IsPrimaryButtonEnabled = name.Text.Trim().Length > 0 && single.Value > 0 && multi.Value > 0;
        name.TextChanged += (_, _) => Check();
        single.ValueChanged += (_, _) => Check();
        multi.ValueChanged += (_, _) => Check();
        Check();
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return null;
        return new OtherDevice(Guid.NewGuid(), name.Text.Trim(), (int)single.Value, (int)multi.Value);
    }

    public static async Task<bool> DeleteRun(XamlRoot root, ElementTheme theme, BenchRun run)
    {
        var dialog = Make(root, theme, "Delete this run?", $"{Wording.When(run.At, DateTimeOffset.Now)}, {Wording.Number(run.SingleCore)} / {Wording.Number(run.MultiCore)}. You can't get it back.", "Delete", "Keep");
        dialog.DefaultButton = ContentDialogButton.Close;
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return false;
        App.Store.Delete(run.Id);
        return true;
    }

    public static async Task DeleteAllRuns(XamlRoot root, ElementTheme theme)
    {
        var dialog = Make(root, theme, "Delete every run?", "All your PF Bench results on this PC will be deleted. You can't get them back.", "Delete all", "Keep");
        dialog.DefaultButton = ContentDialogButton.Close;
        if (await dialog.ShowAsync() == ContentDialogResult.Primary) App.Store.DeleteAllRuns();
    }
}
