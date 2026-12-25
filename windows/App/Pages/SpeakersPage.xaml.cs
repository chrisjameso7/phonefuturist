using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PFLabs.Core;
using Windows.Media.Core;
using Windows.Media.Playback;

namespace PFLabs.Pages;

public sealed partial class SpeakersPage : Page
{
    MediaPlayer? player;
    readonly HashSet<string> heard = [];

    public SpeakersPage()
    {
        InitializeComponent();
        Loaded += (_, _) => Show();
        Unloaded += (_, _) => { player?.Dispose(); player = null; };
    }

    void Show()
    {
        var last = App.Store.Checks.FirstOrDefault(c => c.Kind == HandsOnCheck.Sound);
        About.Text = last is null ? "Checks both sides and listens for rattles" : $"{Wording.When(last.At, DateTimeOffset.Now)}: {(last.Clean ? "no faults" : "a fault was heard")}";
        GoodButton.IsEnabled = heard.Count == 3;
        FaultButton.IsEnabled = heard.Count > 0;
    }

    void OnPlay(object sender, RoutedEventArgs e)
    {
        var which = (string)((Button)sender).Tag;
        player ??= new MediaPlayer();
        player.Source = MediaSource.CreateFromStream(new MemoryStream(Tone.Wav(which)).AsRandomAccessStream(), "audio/wav");
        player.Play();
        heard.Add(which);
        Show();
    }

    void Save(bool clean)
    {
        App.Store.Add(new HandsOnCheck(Guid.NewGuid(), DateTimeOffset.Now, HandsOnCheck.Sound, clean, clean ? "Left, right and sweep, by ear" : "Fault heard"));
        heard.Clear();
        Show();
    }

    void OnGood(object sender, RoutedEventArgs e) => Save(true);
    void OnFault(object sender, RoutedEventArgs e) => Save(false);
}
