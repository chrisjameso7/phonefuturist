using System.Runtime.InteropServices;
using Microsoft.Windows.AppNotifications;
using Microsoft.Windows.AppNotifications.Builder;
using PFLabs.Core;

namespace PFLabs.Services;

/// <summary>A Windows notification when a test ends and the app isn't in front.</summary>
public static partial class Notices
{
    static bool ready;

    [LibraryImport("user32")] private static partial nint GetForegroundWindow();

    public static void Start()
    {
        try
        {
            AppNotificationManager.Default.NotificationInvoked += (_, e) =>
            {
                var id = e.Arguments.TryGetValue("open", out var text) && Guid.TryParse(text, out var parsed) ? parsed : (Guid?)null;
                App.Window.DispatcherQueue.TryEnqueue(() => App.Window.ComeForward(id));
            };
            AppNotificationManager.Default.Register();
            ready = true;
        }
        catch (Exception e) when (e is COMException or InvalidOperationException or NotSupportedException or UnauthorizedAccessException) { }  // notifications are turned off by policy
    }

    public static void TestEnded(string test, Guid id, string result)
    {
        if (!ready || !App.Store.Settings.Notify || GetForegroundWindow() == App.Window.Handle) return;
        try
        {
            AppNotificationManager.Default.Show(new AppNotificationBuilder().AddArgument("open", id.ToString()).AddText($"{test} finished").AddText(result)
                .AddButton(new AppNotificationButton("See result").AddArgument("open", id.ToString())).BuildNotification());
        }
        catch (COMException) { }
    }

    public static void Stop()
    {
        if (!ready) return;
        try { AppNotificationManager.Default.Unregister(); } catch (COMException) { }
    }
}
