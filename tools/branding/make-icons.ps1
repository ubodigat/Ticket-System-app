# Erzeugt alle App-Icons aus docs/branding/ubodigat-logo-neutral.svg (komplettes Logo "U: Bodigat").
#
# Das SVG enthaelt neben Pfaden eingebettete PNG-Bilder (Gesicht) und laesst sich deshalb nicht als
# Android-VectorDrawable importieren. Es wird mit Edge headless gerastert und mit System.Drawing skaliert.
#
# Aufruf (Projektwurzel):  powershell -ExecutionPolicy Bypass -File tools\branding\make-icons.ps1
# Ausgabe:
#   app/src/main/res/mipmap-*/ic_launcher_foreground.png   Vordergrund des adaptiven Icons (108 dp)
#   app/src/main/res/mipmap-*/ic_launcher_monochrome.png   Themen-Icon (Android 13+), einfarbig
#   app/src/main/res/drawable-nodpi/ubodigat_logo.png       Logo fuer Anmelde-/Einrichtungsseite
#   docs/branding/store-icon-512.png                        Play-Store-Icon
#   docs/branding/app-icon-1024.png                         Vorlage fuer iOS (ohne Transparenz)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$svg = Join-Path $root 'docs\branding\ubodigat-logo-neutral.svg'
$res = Join-Path $root 'app\src\main\res'
$work = Join-Path $env:TEMP 'ubodigat-icons'
New-Item -ItemType Directory -Force -Path $work | Out-Null
$raster = Join-Path $work ("logo-raster-{0}.png" -f (Get-Date -Format 'yyyyMMddHHmmssfff'))

# 1) SVG rastern (doppelte Groesse des viewBox 998 x 734.75, transparenter Hintergrund).
$edge = @("${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe", "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe") |
    Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $edge) { throw 'Microsoft Edge nicht gefunden (wird zum Rastern des SVG gebraucht).' }
if (Test-Path $raster) { Remove-Item $raster }
$svgUrl = 'file:///' + ($svg -replace '\\', '/' -replace ' ', '%20' -replace '\[', '%5B' -replace '\]', '%5D')
$edgeArgs = @('--headless=new', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1',
    '--default-background-color=00000000', '--window-size=1996,1470', "--user-data-dir=$work\edge-profile",
    "--screenshot=$raster", $svgUrl)
Start-Process -FilePath $edge -ArgumentList $edgeArgs -Wait -WindowStyle Hidden
if (-not (Test-Path $raster)) { throw "Rastern fehlgeschlagen: $raster fehlt." }

# 2) Auf sichtbaren Inhalt zuschneiden.
$stream = New-Object System.IO.MemoryStream(, [System.IO.File]::ReadAllBytes($raster))
$loaded = [System.Drawing.Bitmap]::FromStream($stream)
$src = New-Object System.Drawing.Bitmap($loaded)
$loaded.Dispose(); $stream.Dispose()
Remove-Item $raster -ErrorAction SilentlyContinue
$minX = $src.Width; $minY = $src.Height; $maxX = -1; $maxY = -1
$rect = New-Object System.Drawing.Rectangle(0, 0, $src.Width, $src.Height)
$data = $src.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::ReadOnly, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$bytes = New-Object byte[] ($data.Stride * $src.Height)
[System.Runtime.InteropServices.Marshal]::Copy($data.Scan0, $bytes, 0, $bytes.Length)
$src.UnlockBits($data)
Write-Output ("Eckpixel BGRA: {0},{1},{2},{3}" -f $bytes[0], $bytes[1], $bytes[2], $bytes[3])
# Sichtbar = deutlich deckend und nicht (fast) weiss; die eingebetteten Bilder haben halbtransparente/weisse Raender.
for ($y = 0; $y -lt $src.Height; $y++) {
    $row = $y * $data.Stride
    for ($x = 0; $x -lt $src.Width; $x++) {
        $i = $row + $x * 4
        if ($bytes[$i + 3] -gt 48 -and ([int]$bytes[$i] + $bytes[$i + 1] + $bytes[$i + 2]) -lt 690) {
            if ($x -lt $minX) { $minX = $x }; if ($x -gt $maxX) { $maxX = $x }
            if ($y -lt $minY) { $minY = $y }; if ($y -gt $maxY) { $maxY = $y }
        }
    }
}
if ($maxX -lt 0) { throw 'Gerastertes Logo ist leer (Transparenz?).' }
$crop = New-Object System.Drawing.Rectangle($minX, $minY, ($maxX - $minX + 1), ($maxY - $minY + 1))
$logo = $src.Clone($crop, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$src.Dispose()
Write-Output "Logo: $($logo.Width) x $($logo.Height) px"

function New-Canvas([int]$w, [int]$h, $background) {
    $bmp = New-Object System.Drawing.Bitmap($w, $h, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
    if ($background) { $g.Clear($background) } else { $g.Clear([System.Drawing.Color]::Transparent) }
    return @($bmp, $g)
}

# Logo zentriert so einpassen, dass es vollstaendig in einen Kreis mit Durchmesser $diameter passt.
function Draw-LogoInCircle($g, [double]$canvas, [double]$diameter, $image) {
    $ratio = $image.Width / $image.Height
    $h = $diameter / [Math]::Sqrt(1 + $ratio * $ratio)
    $w = $h * $ratio
    $g.DrawImage($image, [single](($canvas - $w) / 2), [single](($canvas - $h) / 2), [single]$w, [single]$h)
}

function Save-Png($bmp, [string]$path) {
    New-Item -ItemType Directory -Force -Path (Split-Path $path) | Out-Null
    $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
}

# Einfarbige Variante (weiss + Alpha) fuer das Themen-Icon; die Farbe setzt das System.
$mono = $logo.Clone()
for ($y = 0; $y -lt $mono.Height; $y++) { for ($x = 0; $x -lt $mono.Width; $x++) {
    $a = $mono.GetPixel($x, $y).A
    $mono.SetPixel($x, $y, [System.Drawing.Color]::FromArgb($a, 255, 255, 255))
} }

$white = [System.Drawing.Color]::White
$densities = [ordered]@{ 'mdpi' = 1.0; 'hdpi' = 1.5; 'xhdpi' = 2.0; 'xxhdpi' = 3.0; 'xxxhdpi' = 4.0 }
foreach ($d in $densities.GetEnumerator()) {
    $s = $d.Value
    # Adaptives Icon: 108 dp, sichtbare Sicherheitszone 66 dp -> Logo passt bei jeder Maske ganz hinein.
    $size = [int](108 * $s)
    foreach ($variant in @(@('ic_launcher_foreground', $logo), @('ic_launcher_monochrome', $mono))) {
        $bmp, $g = New-Canvas $size $size $null
        Draw-LogoInCircle $g $size (66 * $s) $variant[1]
        Save-Png $bmp (Join-Path $res "mipmap-$($d.Key)\$($variant[0]).png"); $g.Dispose(); $bmp.Dispose()
    }
    # Keine Fallback-Bitmaps: bei minSdk 30 nutzt Android immer mipmap-anydpi/ic_launcher*.xml.
}

# Logo fuer Anmelde-/Einrichtungsseite (transparent, zugeschnitten, max. 1024 px breit).
$scale = [Math]::Min(1.0, 1024 / $logo.Width)
$bmp, $g = New-Canvas ([int]($logo.Width * $scale)) ([int]($logo.Height * $scale)) $null
$g.DrawImage($logo, 0, 0, [single]($logo.Width * $scale), [single]($logo.Height * $scale))
Save-Png $bmp (Join-Path $res 'drawable-nodpi\ubodigat_logo.png'); $g.Dispose(); $bmp.Dispose()

# Store-/iOS-Vorlagen: weisser Hintergrund, keine Transparenz (App Store verlangt das fuer 1024 px).
foreach ($store in @(@(512, 'store-icon-512.png'), @(1024, 'app-icon-1024.png'))) {
    $n = $store[0]
    $bmp, $g = New-Canvas $n $n $white
    # Store-Masken sind abgerundete Quadrate -> ueber die Breite einpassen statt in einen Kreis.
    $w = $n * 0.84; $h = $w * $logo.Height / $logo.Width
    $g.DrawImage($logo, [single](($n - $w) / 2), [single](($n - $h) / 2), [single]$w, [single]$h)
    $flat = New-Object System.Drawing.Bitmap($n, $n, [System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $fg = [System.Drawing.Graphics]::FromImage($flat); $fg.DrawImage($bmp, 0, 0, $n, $n); $fg.Dispose()
    Save-Png $flat (Join-Path $root "docs\branding\$($store[1])"); $flat.Dispose(); $g.Dispose(); $bmp.Dispose()
}
# iOS-App-Icon (Asset-Katalog der Xcode-Huelle) = 1024er-Vorlage ohne Transparenz.
$iosIcon = Join-Path $root 'iosApp\Resources\Assets.xcassets\AppIcon.appiconset\app-icon-1024.png'
New-Item -ItemType Directory -Force -Path (Split-Path $iosIcon) | Out-Null
[System.IO.File]::Copy((Join-Path $root 'docs\branding\app-icon-1024.png'), $iosIcon, $true)

$logo.Dispose(); $mono.Dispose()
Write-Output 'Fertig.'
