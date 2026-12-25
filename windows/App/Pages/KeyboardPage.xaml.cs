using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using PFLabs.Controls;
using PFLabs.Core;
using PFLabs.Services;
using Windows.System;

namespace PFLabs.Pages;

public sealed partial class KeyboardPage : Page
{
    // Label, key code, width in keys. "Extended" keys share a code with another key: right Ctrl, right Alt.
    static readonly (string Label, int Code, double Wide)[][] Rows =
    [
        [("Esc", 27, 1), ("F1", 112, 1), ("F2", 113, 1), ("F3", 114, 1), ("F4", 115, 1), ("F5", 116, 1), ("F6", 117, 1), ("F7", 118, 1), ("F8", 119, 1), ("F9", 120, 1), ("F10", 121, 1), ("F11", 122, 1), ("F12", 123, 1), ("Del", 46, 2)],
        [("`", 192, 1), ("1", 49, 1), ("2", 50, 1), ("3", 51, 1), ("4", 52, 1), ("5", 53, 1), ("6", 54, 1), ("7", 55, 1), ("8", 56, 1), ("9", 57, 1), ("0", 48, 1), ("-", 189, 1), ("=", 187, 1), ("Backspace", 8, 2)],
        [("Tab", 9, 1.5), ("Q", 81, 1), ("W", 87, 1), ("E", 69, 1), ("R", 82, 1), ("T", 84, 1), ("Y", 89, 1), ("U", 85, 1), ("I", 73, 1), ("O", 79, 1), ("P", 80, 1), ("[", 219, 1), ("]", 221, 1), ("\\", 220, 1.5)],
        [("Caps", 20, 1.75), ("A", 65, 1), ("S", 83, 1), ("D", 68, 1), ("F", 70, 1), ("G", 71, 1), ("H", 72, 1), ("J", 74, 1), ("K", 75, 1), ("L", 76, 1), (";", 186, 1), ("'", 222, 1), ("Enter", 13, 2.25)],
        [("Shift", 160, 2.25), ("Z", 90, 1), ("X", 88, 1), ("C", 67, 1), ("V", 86, 1), ("B", 66, 1), ("N", 78, 1), ("M", 77, 1), (",", 188, 1), (".", 190, 1), ("/", 191, 1), ("Shift", 161, 2.75)],
        [("Ctrl", 162, 1.5), ("Alt", 164, 1.5), ("Space", 32, 5.5), ("Alt", 165, 1.25), ("Ctrl", 163, 1.25), ("◄", 37, 1), ("▲", 38, 1), ("▼", 40, 1), ("►", 39, 1)],
    ];

    readonly Dictionary<int, Border> keys = [];
    readonly HashSet<int> pressed = [];
    bool listening;

    public KeyboardPage()
    {
        InitializeComponent();
        foreach (var row in Rows)
        {
            var line = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6 };
            foreach (var (label, code, wide) in row)
            {
                var text = Styles.Text(label);
                (text.HorizontalAlignment, text.VerticalAlignment) = (HorizontalAlignment.Center, VerticalAlignment.Center);
                var key = new Border { Style = Styles.Of("PfKey"), Width = wide * 52 + (wide - 1) * 6, Height = 48, Child = text };
                keys[code] = key;
                line.Children.Add(key);
            }
            Board.Children.Add(line);
        }
        Loaded += (_, _) => { App.Window.Content.PreviewKeyDown += OnKey; App.Window.Content.PreviewKeyUp += OnKeyUp; Show(); };
        Unloaded += (_, _) => { App.Window.Content.PreviewKeyDown -= OnKey; App.Window.Content.PreviewKeyUp -= OnKeyUp; };
    }

    void Show()
    {
        var last = App.Store.Checks.FirstOrDefault(c => c.Kind == HandsOnCheck.Keyboard);
        About.Text = listening ? "Press every key" : last is null ? "Checks that every key works" : $"{Wording.When(last.At, DateTimeOffset.Now)}: {(last.Clean ? "every key works" : last.Detail.ToLowerInvariant())}";
        Count.Text = $"{pressed.Count} of {keys.Count} keys pressed";
        StartButton.Visibility = listening ? Visibility.Collapsed : Visibility.Visible;
        GoodButton.Visibility = FaultButton.Visibility = listening ? Visibility.Visible : Visibility.Collapsed;
    }

    void OnStart(object sender, RoutedEventArgs e)
    {
        pressed.Clear();
        foreach (var key in keys.Values) key.Style = Styles.Of("PfKey");
        listening = true;
        Show();
    }

    void Press(int code)
    {
        if (!keys.TryGetValue(code, out var key) || !pressed.Add(code)) return;
        key.Style = Styles.Of("PfKeyPressed");
        Show();
    }

    static int Code(KeyRoutedEventArgs e) => e.Key switch
    {
        VirtualKey.Shift => e.KeyStatus.ScanCode == 54 ? 161 : 160,
        VirtualKey.Control => e.KeyStatus.IsExtendedKey ? 163 : 162,
        VirtualKey.Menu => e.KeyStatus.IsExtendedKey ? 165 : 164,
        _ => (int)e.Key,
    };

    // While listening, no key does its usual job: Tab doesn't move, Space doesn't press a button.
    void OnKey(object sender, KeyRoutedEventArgs e)
    {
        if (!listening) return;
        Press(Code(e));
        e.Handled = true;
    }

    void OnKeyUp(object sender, KeyRoutedEventArgs e)
    {
        if (!listening) return;
        Press(Code(e));
        e.Handled = true;
    }

    void Save(bool clean, string detail)
    {
        listening = false;
        App.Store.Add(new HandsOnCheck(Guid.NewGuid(), DateTimeOffset.Now, HandsOnCheck.Keyboard, clean, detail));
        Show();
    }

    void OnGood(object sender, RoutedEventArgs e) => Save(true, $"{pressed.Count} keys pressed");

    void OnFault(object sender, RoutedEventArgs e)
    {
        var missing = Rows.SelectMany(r => r).Where(k => !pressed.Contains(k.Code)).Select(k => k.Label).ToList();
        Save(false, missing.Count is > 0 and <= 8 ? $"Not working: {string.Join(" ", missing)}" : "A key is faulty");
    }
}
