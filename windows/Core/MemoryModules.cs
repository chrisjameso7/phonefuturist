using System.Buffers.Binary;
using System.Text;

namespace PFLabs.Core;

public sealed record MemoryModule(int Mb, int SpeedMts, string Type, string? Maker);

/// <summary>Reads the memory sticks from the PC's SMBIOS table (type 17 in the DMTF standard).</summary>
public static class MemoryModules
{
    /// <param name="raw">What Windows' GetSystemFirmwareTable('RSMB') returns: eight bytes of header, then the table.</param>
    public static (IReadOnlyList<MemoryModule> Modules, int Slots) Parse(ReadOnlySpan<byte> raw)
    {
        var modules = new List<MemoryModule>();
        var slots = 0;
        if (raw.Length < 8) return (modules, 0);
        var t = raw[8..];
        for (var at = 0; at + 4 <= t.Length;)
        {
            int type = t[at], length = t[at + 1];
            if (length < 4 || at + length > t.Length) break;
            var s = t.Slice(at, length);
            // The strings follow the structure, each ending in a zero, with an extra zero after the last.
            var end = at + length;
            while (end + 1 < t.Length && (t[end] != 0 || t[end + 1] != 0)) end++;
            var strings = t[(at + length)..Math.Min(end, t.Length)];
            if (type == 17 && length >= 0x15)
            {
                slots++;
                int size = BinaryPrimitives.ReadUInt16LittleEndian(s[0x0C..]);
                var mb = size switch
                {
                    0 or 0xFFFF => 0,
                    0x7FFF when length >= 0x20 => (int)(BinaryPrimitives.ReadUInt32LittleEndian(s[0x1C..]) & 0x7FFFFFFF),
                    _ => (size & 0x8000) != 0 ? (size & 0x7FFF) / 1024 : size,
                };
                int rated = length >= 0x17 ? BinaryPrimitives.ReadUInt16LittleEndian(s[0x15..]) : 0, set = length >= 0x22 ? BinaryPrimitives.ReadUInt16LittleEndian(s[0x20..]) : 0;
                if (mb > 0) modules.Add(new MemoryModule(mb, set > 0 && set != 0xFFFF ? set : rated, TypeName(s[0x12]), length >= 0x18 ? Text(strings, s[0x17]) : null));
            }
            at = end + 2;
            if (type == 127) break;
        }
        return (modules, slots);
    }

    static string TypeName(byte code) => code switch { 0x18 => "DDR3", 0x1A => "DDR4", 0x1B => "LPDDR", 0x1C => "LPDDR2", 0x1D => "LPDDR3", 0x1E => "LPDDR4", 0x22 => "DDR5", 0x23 => "LPDDR5", _ => "Memory" };

    static string? Text(ReadOnlySpan<byte> strings, int number)
    {
        if (number == 0) return null;
        for (var i = 1; !strings.IsEmpty; i++)
        {
            var stop = strings.IndexOf((byte)0);
            var one = stop < 0 ? strings : strings[..stop];
            if (i == number) return Encoding.ASCII.GetString(one).Trim() is { Length: > 0 } s && !s.All(c => c is '0' or ' ') ? s : null;
            strings = stop < 0 ? default : strings[(stop + 1)..];
        }
        return null;
    }

    /// <summary>"2 × 16 GB DDR4 at 3200 MT/s"</summary>
    public static string? Describe(IReadOnlyList<MemoryModule> modules)
    {
        if (modules.Count == 0) return null;
        var first = modules[0];
        var size = modules.All(m => m.Mb == first.Mb) ? $"{modules.Count} × {first.Mb / 1024.0:0.#} GB" : string.Join(" + ", modules.Select(m => $"{m.Mb / 1024.0:0.#} GB"));
        return $"{size} {first.Type}" + (first.SpeedMts > 0 ? $" at {first.SpeedMts} MT/s" : "");
    }
}
