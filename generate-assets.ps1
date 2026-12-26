Add-Type -AssemblyName System.Drawing

$drawableDir = "c:\Users\Paulo\Documents\Project_BraveTV\res\drawable"
$assetsDir = "c:\Users\Paulo\Documents\Project_BraveTV\assets"
$lionPath = "c:\Users\Paulo\Documents\Project_BraveTV\brand\brave_lion_256.png"

New-Item -ItemType Directory -Force -Path $drawableDir, $assetsDir | Out-Null
Copy-Item -Path $lionPath -Destination "$assetsDir\brave_lion.png" -Force

$lion = [System.Drawing.Image]::FromFile($lionPath)

# 1. App Icon (512x512) - Authentic Brave Dark Surface + Official Brave Lion
$icon = New-Object System.Drawing.Bitmap 512, 512
$g = [System.Drawing.Graphics]::FromImage($icon)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.Clear([System.Drawing.Color]::FromArgb(255, 20, 21, 25))
$g.DrawImage($lion, 96, 96, 320, 320)
$icon.Save("$drawableDir\icon.png", [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $icon.Dispose()

# 2. Android TV Leanback Banner (320x180) - Clean Brave Android Dark Banner (zero AI glow)
$banner = New-Object System.Drawing.Bitmap 320, 180
$gb = [System.Drawing.Graphics]::FromImage($banner)
$gb.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
$gb.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$gb.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit

$gb.Clear([System.Drawing.Color]::FromArgb(255, 20, 21, 25))

# Subtle Brave orange top accent hairline (2px)
$orangeBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 251, 84, 43))
$gb.FillRectangle($orangeBrush, 0, 0, 320, 4)

# Official Brave Lion mark
$gb.DrawImage($lion, 46, 44, 92, 92)

# Clean Brave wordmark
$titleFont = New-Object System.Drawing.Font("Segoe UI", 28, [System.Drawing.FontStyle]::Bold)
$whiteBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 240, 242, 246))
$gb.DrawString("Brave", $titleFont, $whiteBrush, 152, 62)

$banner.Save("$drawableDir\banner.png", [System.Drawing.Imaging.ImageFormat]::Png)
$gb.Dispose(); $banner.Dispose()
$lion.Dispose()

Write-Host "Generated authentic Brave Lion icon.png, banner.png, and assets/brave_lion.png!"
