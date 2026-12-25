namespace PFLabs.Core;

/// <summary>The speaker test's sounds, made on the spot as 16-bit stereo WAV.</summary>
public static class Tone
{
    const int Rate = 48000;

    /// <param name="which">"left", "right" or "sweep".</param>
    public static byte[] Wav(string which)
    {
        var sweep = which == "sweep";
        var seconds = sweep ? 8.0 : 1.5;
        var count = (int)(Rate * seconds);
        var bytes = new byte[44 + count * 4];
        using var w = new BinaryWriter(new MemoryStream(bytes));
        w.Write("RIFF"u8); w.Write(bytes.Length - 8); w.Write("WAVEfmt "u8); w.Write(16); w.Write((short)1); w.Write((short)2);
        w.Write(Rate); w.Write(Rate * 4); w.Write((short)4); w.Write((short)16); w.Write("data"u8); w.Write(count * 4);
        double phase = 0;
        for (var i = 0; i < count; i++)
        {
            // The sweep climbs evenly by ear, from 100 Hz to 8 kHz.
            var hz = sweep ? 100 * Math.Pow(80, i / (double)count) : 440;
            phase += 2 * Math.PI * hz / Rate;
            // Quarter volume, eased in and out so it doesn't click.
            var fade = Math.Min(1, Math.Min(i, count - 1 - i) / (Rate * 0.05));
            var value = (short)(Math.Sin(phase) * 0.25 * fade * short.MaxValue);
            w.Write(which == "right" ? (short)0 : value);
            w.Write(which == "left" ? (short)0 : value);
        }
        return bytes;
    }
}
