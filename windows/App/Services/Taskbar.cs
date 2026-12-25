using System.Runtime.InteropServices;

namespace PFLabs.Services;

/// <summary>Progress on the taskbar button.</summary>
public sealed class Taskbar(nint window)
{
    [ComImport, Guid("ea1afb91-9e28-4b86-90e9-9e9f8a5eefaf"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface ITaskbarList3
    {
        void HrInit();
        void AddTab(nint hwnd);
        void DeleteTab(nint hwnd);
        void ActivateTab(nint hwnd);
        void SetActiveAlt(nint hwnd);
        void MarkFullscreenWindow(nint hwnd, [MarshalAs(UnmanagedType.Bool)] bool fullscreen);
        void SetProgressValue(nint hwnd, ulong completed, ulong total);
        void SetProgressState(nint hwnd, int state);
    }

    [ComImport, Guid("56fdf344-fd6d-11d0-958a-006097c9a090")] class TaskbarInstance;

    readonly ITaskbarList3? list = Create();

    static ITaskbarList3? Create()
    {
        try
        {
            var made = (ITaskbarList3)new TaskbarInstance();
            made.HrInit();
            return made;
        }
        catch (Exception e) when (e is COMException or InvalidCastException or NotImplementedException) { return null; }
    }

    public void Show(double? fraction)
    {
        if (list is null) return;
        try
        {
            list.SetProgressState(window, fraction is null ? 0 : 2);
            if (fraction is { } f) list.SetProgressValue(window, (ulong)(f * 100), 100);
        }
        catch (COMException) { }  // no taskbar, for example in a remote session
    }
}
