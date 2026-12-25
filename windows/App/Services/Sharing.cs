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

    /// <summary>Saves the PF Bench runs as a spreadsheet file. True when a file was written.</summary>
    public static Task<bool> Export(IReadOnlyList<BenchRun> runs) => runs.Count == 0 ? Task.FromResult(false)
        : Save(runs.Count == 1 ? $"PF Bench {runs[0].At:yyyy-MM-dd}" : "PF Labs results", "Spreadsheet (CSV)", ".csv", RunStore.Csv(runs));

    public static async Task<bool> Save(string name, string type, string extension, string text)
    {
        var picker = new FileSavePicker { SuggestedStartLocation = PickerLocationId.DocumentsLibrary, SuggestedFileName = name };
        picker.FileTypeChoices.Add(type, [extension]);
        WinRT.Interop.InitializeWithWindow.Initialize(picker, App.Window.Handle);
        if (await picker.PickSaveFileAsync() is not { } file) return false;
        // The byte order mark tells Excel the file is UTF-8.
        await File.WriteAllTextAsync(file.Path, text, new System.Text.UTF8Encoding(true));
        return true;
    }
}
