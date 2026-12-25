using PFLabs.Core;
using Windows.ApplicationModel.DataTransfer;
using Windows.Storage.Pickers;

namespace PFLabs.Services;

public static class Sharing
{
    public static void Copy(BenchRun run) => Copy(Wording.Summary(run));

    public static void Copy(string text)
    {
        var data = new DataPackage();
        data.SetText(text);
        Clipboard.SetContent(data);
    }

    /// <summary>Saves the runs as a spreadsheet file. True when a file was written.</summary>
    public static async Task<bool> Export(IReadOnlyList<BenchRun> runs)
    {
        if (runs.Count == 0) return false;
        var picker = new FileSavePicker { SuggestedStartLocation = PickerLocationId.DocumentsLibrary, SuggestedFileName = runs.Count == 1 ? $"PF Bench {runs[0].At:yyyy-MM-dd}" : "PF Labs results" };
        picker.FileTypeChoices.Add("Spreadsheet (CSV)", [".csv"]);
        WinRT.Interop.InitializeWithWindow.Initialize(picker, App.Window.Handle);
        if (await picker.PickSaveFileAsync() is not { } file) return false;
        // The byte order mark tells Excel the file is UTF-8.
        await File.WriteAllTextAsync(file.Path, RunStore.Csv(runs), new System.Text.UTF8Encoding(true));
        return true;
    }
}
