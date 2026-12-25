# Opens the app on one page, waits, and saves a picture of its window. CI uses this to check the design.
param([string]$App, [string]$Out, [string[]]$With = @(), [int]$Wait = 6, [int]$Width = 0, [int]$Height = 0, [switch]$KeepOpen, [switch]$Screen)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing, System.Windows.Forms
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class Shot {
  public struct Rect { public int L, T, R, B; }
  [DllImport("dwmapi.dll")] public static extern int DwmGetWindowAttribute(IntPtr h, int a, out Rect r, int size);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int w, int hgt, uint flags);
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
}
'@
[void][Shot]::SetProcessDPIAware()
$p = Start-Process $App -ArgumentList $With -PassThru
for ($i = 0; $i -lt 60 -and $p.MainWindowHandle -eq 0; $i++) { Start-Sleep -Milliseconds 500; $p.Refresh(); if ($p.HasExited) { throw "The app closed itself with code $($p.ExitCode)" } }
if ($p.MainWindowHandle -eq 0) { throw 'The app never opened a window' }
$h = $p.MainWindowHandle
if ($Width) { [void][Shot]::SetWindowPos($h, 0, 0, 0, $Width, $Height, 0x0040) }
[void][Shot]::SetForegroundWindow($h)
Start-Sleep -Seconds $Wait
$p.Refresh(); if ($p.HasExited) { throw "The app closed itself with code $($p.ExitCode)" }
$r = New-Object Shot+Rect
[void][Shot]::DwmGetWindowAttribute($h, 9, [ref]$r, 16)
if ($Screen) { $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds; $r.L = 0; $r.T = 0; $r.R = $b.Width; $r.B = $b.Height }
$bmp = New-Object System.Drawing.Bitmap ($r.R - $r.L), ($r.B - $r.T)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.CopyFromScreen($r.L, $r.T, 0, 0, $bmp.Size)
$bmp.Save($Out)
Write-Host "$Out $($bmp.Width) x $($bmp.Height)"
if ($KeepOpen) { return $p }
Stop-Process -Id $p.Id -Force
