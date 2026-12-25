using System.Runtime.InteropServices;
using Microsoft.Win32;
using PFLabs.Core;

namespace PFLabs.Services;

/// <summary>What this PC is and how it's powered.</summary>
public static partial class ThisPc
{
    [StructLayout(LayoutKind.Sequential)]
    struct PowerStatus { public byte AcLine, BatteryFlag, BatteryPercent, SaverOn; public int LifeTime, FullLifeTime; }

    [LibraryImport("kernel32")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool GetSystemPowerStatus(out PowerStatus status);
    [LibraryImport("powrprof")] private static partial uint PowerGetEffectiveOverlayScheme(out Guid scheme);
    [LibraryImport("kernel32")] private static partial uint SetThreadExecutionState(uint flags);

    static string? Read(string key, string name) => Registry.GetValue(@"HKEY_LOCAL_MACHINE\HARDWARE\DESCRIPTION\System\" + key, name, null) as string;

    public static string Name { get; } = Wording.PcName(Read("BIOS", "SystemManufacturer"), Read("BIOS", "SystemProductName"), Read("BIOS", "SystemVersion"), Read("BIOS", "BaseBoardProduct"));
    public static string? Processor { get; } = Wording.ProcessorName(Read(@"CentralProcessor\0", "ProcessorNameString"));
    public static string Windows { get; } = Environment.OSVersion.Version.Build >= 22000 ? "Windows 11" : "Windows 10";
    /// <summary>Installed memory, rounded up from what Windows can use (31.8 GB means 32).</summary>
    public static int MemoryGb { get; } = Rounded(GC.GetGCMemoryInfo().TotalAvailableMemoryBytes);

    static int Rounded(long bytes)
    {
        var gb = (int)Math.Ceiling(bytes / 1073741824.0);
        return gb % 2 == 0 || gb < 3 ? gb : gb + 1;
    }

    public static RunConditions Conditions(double? otherApps)
    {
        GetSystemPowerStatus(out var p);
        var hasBattery = (p.BatteryFlag & 128) == 0 && p.BatteryFlag != 255;
        return new RunConditions { PluggedIn = hasBattery ? p.AcLine == 1 : null, BatterySaver = p.SaverOn == 1, PowerMode = PowerMode(), OtherAppsPercent = otherApps };
    }

    static string? PowerMode()
    {
        if (PowerGetEffectiveOverlayScheme(out var id) != 0) return null;
        return id.ToString() switch
        {
            "ded574b5-45a0-4f42-8737-46345c09c238" => "Best performance",
            "961cc777-2547-4f9d-8174-7d86181b8a7a" => "Best power efficiency",
            "00000000-0000-0000-0000-000000000000" => "Balanced",
            _ => null,
        };
    }

    /// <summary>Keeps the PC and screen awake during a run.</summary>
    public static void StayAwake(bool on) => SetThreadExecutionState(on ? 0x80000003u : 0x80000000u);
}
