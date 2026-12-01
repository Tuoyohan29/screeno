# Screeno (secours) : capture l'écran en boucle et écrit chaque image JPEG sur stdout,
# précédée de sa taille (4 octets, little-endian). Le curseur souris est dessiné en rouge.
param([int]$Qualite = 55, [int]$PauseMs = 80)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing, System.Windows.Forms
Add-Type @'
using System; using System.Runtime.InteropServices;
public static class Dpi { [DllImport("user32.dll")] public static extern bool SetProcessDPIAware(); }
'@
[Dpi]::SetProcessDPIAware() | Out-Null
$codec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq 'image/jpeg' }
$params = New-Object System.Drawing.Imaging.EncoderParameters 1
$params.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter ([System.Drawing.Imaging.Encoder]::Quality), ([long]$Qualite)
$out = [Console]::OpenStandardOutput()
$rouge = New-Object System.Drawing.Pen ([System.Drawing.Color]::Red), 4
while ($true) {
  try {
    $z = [System.Windows.Forms.SystemInformation]::VirtualScreen
    $bmp = New-Object System.Drawing.Bitmap $z.Width, $z.Height
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.CopyFromScreen($z.X, $z.Y, 0, 0, $bmp.Size)
    $c = [System.Windows.Forms.Cursor]::Position
    $x = $c.X - $z.X; $y = $c.Y - $z.Y
    $g.DrawEllipse($rouge, $x - 14, $y - 14, 28, 28)
    $g.DrawLine($rouge, $x - 22, $y, $x + 22, $y); $g.DrawLine($rouge, $x, $y - 22, $x, $y + 22)
    $ms = New-Object System.IO.MemoryStream
    $bmp.Save($ms, $codec, $params)
    $g.Dispose(); $bmp.Dispose()
    $buf = $ms.ToArray(); $ms.Dispose()
    $out.Write([BitConverter]::GetBytes([int]$buf.Length), 0, 4)
    $out.Write($buf, 0, $buf.Length)
    $out.Flush()
  } catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    Start-Sleep -Milliseconds 500
  }
  Start-Sleep -Milliseconds $PauseMs
}
