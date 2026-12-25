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

    // ---- Parts, for the Inspector and the passport

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    public unsafe struct GraphicsChip
    {
        public ulong Dedicated, Shared, Driver;
        fixed ushort name[128];  // UTF-16; ushort because the import generator won't take char here
        public readonly string Name { get { fixed (ushort* p = name) return new string((char*)p); } }
        public readonly string DriverVersion => Driver == 0 ? "" : $"{Driver >> 48}.{Driver >> 32 & 0xFFFF}.{Driver >> 16 & 0xFFFF}.{Driver & 0xFFFF}";
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    public unsafe struct Drive
    {
        public ulong Bytes;
        public int Bus, Spins;
        fixed ushort name[128];  // UTF-16; ushort because the import generator won't take char here
        public readonly string Name { get { fixed (ushort* p = name) return new string((char*)p); } }
        public readonly string Kind => (Bus, Spins) switch { (17, _) => "NVMe SSD", (_, 0) => "SSD", (_, 1) => "Hard disk", (7, _) => "USB drive", _ => "Drive" };
    }

    [LibraryImport("pfbench")] private static partial int pf_graphics(int index, out GraphicsChip chip);
    [LibraryImport("pfbench")] private static partial int pf_drive(int index, out Drive drive);
    [LibraryImport("pfbench")] private static partial void pf_caches([Out] ulong[] sizes);
    [LibraryImport("pfbench")] private static partial int pf_topology([Out] int[] cpus, [Out] int[] classes, [Out] int[] cores, int capacity);
    [LibraryImport("kernel32")] private static partial uint GetSystemFirmwareTable(uint provider, uint table, [Out] byte[]? buffer, uint size);

    static IReadOnlyList<T> All<T>(Func<int, T?> one) where T : struct
    {
        var list = new List<T>();
        for (var i = 0; i < 32 && one(i) is { } x; i++) list.Add(x);
        return list;
    }

    public static IReadOnlyList<GraphicsChip> GraphicsChips { get; } = All<GraphicsChip>(i => pf_graphics(i, out var g) != 0 ? g : null);
    public static IReadOnlyList<Drive> Drives { get; } = All<Drive>(i => pf_drive(i, out var d) != 0 ? d : null);
    public static ulong[] Caches { get; } = ReadCaches();
    public static (int Cores, int Threads) CoreCount { get; } = ReadCores();
    public static (IReadOnlyList<MemoryModule> Modules, int Slots) Sticks { get; } = ReadSticks();
    public static int? BaseMhz { get; } = Registry.GetValue(@"HKEY_LOCAL_MACHINE\HARDWARE\DESCRIPTION\System\CentralProcessor\0", "~MHz", null) as int?;

    static ulong[] ReadCaches() { var c = new ulong[3]; pf_caches(c); return c; }

    static (int, int) ReadCores()
    {
        int[] cpus = new int[1024], classes = new int[1024], cores = new int[1024];
        var n = pf_topology(cpus, classes, cores, cpus.Length);
        return (cores[..n].Distinct().Count(), n);
    }

    static (IReadOnlyList<MemoryModule>, int) ReadSticks()
    {
        const uint rsmb = 0x52534D42;
        var size = GetSystemFirmwareTable(rsmb, 0, null, 0);
        if (size == 0) return ([], 0);
        var raw = new byte[size];
        return GetSystemFirmwareTable(rsmb, 0, raw, size) == size ? MemoryModules.Parse(raw) : ([], 0);
    }

    [StructLayout(LayoutKind.Sequential)]
    struct TpmInfo { public uint StructVersion, TpmVersion, Interface, Revision; }
    [LibraryImport("tbs")] private static partial uint Tbsi_GetDeviceInfo(uint size, out TpmInfo info);

    /// <summary>"2.0", or null when there's no security chip.</summary>
    public static string? Tpm()
    {
        try { return Tbsi_GetDeviceInfo(16, out var t) == 0 ? t.TpmVersion switch { 1 => "1.2", 2 => "2.0", _ => null } : null; }
        catch (DllNotFoundException) { return null; }
    }

    public static bool? SecureBoot() => Registry.GetValue(@"HKEY_LOCAL_MACHINE\SYSTEM\CurrentControlSet\Control\SecureBoot\State", "UEFISecureBootEnabled", null) is int on ? on == 1 : null;

    public static string WindowsFull
    {
        get
        {
            const string key = @"HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Windows NT\CurrentVersion";
            return $"{Windows} {Registry.GetValue(key, "DisplayVersion", null)}".Trim() + $" (build {Environment.OSVersion.Version.Build}.{Registry.GetValue(key, "UBR", 0)})";
        }
    }

    /// <summary>When Windows last replaced its own core file, which every monthly update does.</summary>
    public static DateOnly? LastUpdate()
    {
        try
        {
            var servicing = new DirectoryInfo(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "servicing", "Packages"));
            return DateOnly.FromDateTime(servicing.EnumerateFiles("Package_for_RollupFix*.mum").Max(f => f.LastWriteTime));
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or InvalidOperationException) { return null; }
    }

    public static global::Windows.Devices.Power.BatteryReport? Battery()
    {
        try
        {
            var report = global::Windows.Devices.Power.Battery.AggregateBattery.GetReport();
            return report.Status == global::Windows.System.Power.BatteryStatus.NotPresent ? null : report;
        }
        catch (Exception e) when (e is COMException or InvalidOperationException) { return null; }
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    unsafe struct DisplayMode
    {
        fixed ushort device[32];
        public ushort SpecVersion, DriverVersion, Size, DriverExtra;
        public uint Fields;
        public int X, Y;
        public uint Orientation, FixedOutput;
        public short Color, Duplex, YResolution, TTOption, Collate;
        fixed ushort form[32];
        public ushort LogPixels;
        public uint BitsPerPel, Width, Height, Flags, Frequency, IcmMethod, IcmIntent, Media, Dither, Reserved1, Reserved2, PanWidth, PanHeight;
    }
    [LibraryImport("user32", EntryPoint = "EnumDisplaySettingsW")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool EnumDisplaySettings(nint device, int mode, ref DisplayMode result);

    /// <summary>The main screen's size in pixels and how many times a second it refreshes.</summary>
    public static unsafe (int Width, int Height, int Hz)? Screen()
    {
        var mode = new DisplayMode { Size = (ushort)sizeof(DisplayMode) };
        return EnumDisplaySettings(0, -1, ref mode) ? ((int)mode.Width, (int)mode.Height, (int)mode.Frequency) : null;
    }

    public static PassportFacts Facts()
    {
        var battery = Battery();
        var system = new DriveInfo(Path.GetPathRoot(Environment.SystemDirectory)!);
        HandsOnCheck? Last(string kind) => App.Store.Checks.FirstOrDefault(c => c.Kind == kind);
        return new PassportFacts
        {
            Device = Name, Processor = Processor, Windows = WindowsFull, LastUpdate = LastUpdate(), SecureBoot = SecureBoot(), Tpm = Tpm(),
            HasBattery = battery is not null, DesignMwh = battery?.DesignCapacityInMilliwattHours, FullMwh = battery?.FullChargeCapacityInMilliwattHours,
            Drive = Drives.Count > 0 ? Drives[0].Name : null, DriveIsSsd = Drives.Count == 0 || Drives[0].Spins < 0 ? null : Drives[0].Spins == 0,
            DriveGb = system.TotalSize / 1e9, FreeGb = system.AvailableFreeSpace / 1e9, MemoryGb = MemoryGb,
            Screen = Screen() is { } s ? $"{s.Width} × {s.Height}, {s.Hz} Hz" : null,
            DisplayCheck = Last(HandsOnCheck.Display), KeyboardCheck = Last(HandsOnCheck.Keyboard), SoundCheck = Last(HandsOnCheck.Sound),
            Bench = App.Store.Latest, BestBench = App.Store.Runs.Where(r => r.Counts).MaxBy(r => r.SingleCore), Throttle = App.Store.Throttles.FirstOrDefault(),
        };
    }
}
