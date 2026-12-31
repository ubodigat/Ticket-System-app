# Uebernimmt genau die im Code verwendeten Material-Icons (Outlined, AutoMirrored.Outlined) als Kotlin-Quelltext nach
# :shared (commonMain). Grund: Die Multiplatform-Variante von material-icons-extended wird nicht mehr weiterentwickelt
# (eingefroren auf 1.7.3) und ist sehr gross; so landen nur die ~60 benutzten Icons in App und iOS-Framework.
#
# Quelle: androidx.compose.material:material-icons-{core,extended}-android Sources-JARs aus dem Gradle-Cache
# (Apache License 2.0, Lizenzkopf bleibt erhalten). Der Paketname wird auf com.ubodigat.ticketsystem.shared.icons
# umgeschrieben, Aufrufer importieren com.ubodigat.ticketsystem.shared.icons.Icons usw.
#
# Aufruf (im Projektordner):  powershell -File tools/icons/sync-icons.ps1
# Fehlt ein JAR, einmal ein Android-Projekt mit material-icons-extended 1.7.x synchronisieren (Quellen laden).

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$target = Join-Path $root 'shared\src\commonMain\kotlin\com\ubodigat\ticketsystem\shared\icons'
$cache = Join-Path $env:USERPROFILE '.gradle\caches\modules-2\files-2.1\androidx.compose.material'
$fromPkg = 'androidx.compose.material.icons'
$toPkg = 'com.ubodigat.ticketsystem.shared.icons'

$jars = @('material-icons-core-android', 'material-icons-extended-android') | ForEach-Object {
    $jar = Get-ChildItem (Join-Path $cache $_) -Recurse -Filter "$_-*-sources.jar" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if (-not $jar) { throw "Sources-JAR fehlt: $_" }
    $jar.FullName
}

# Verwendete Icons im gesamten Quellcode finden.
$sources = Get-ChildItem (Join-Path $root 'app\src'), (Join-Path $root 'shared\src') -Recurse -Filter *.kt |
    Where-Object { $_.FullName -notlike "*\shared\icons\*" }
$used = @{}
foreach ($file in $sources) {
    $text = Get-Content $file.FullName -Raw
    foreach ($m in [regex]::Matches($text, 'Icons\.(AutoMirrored\.Outlined|Outlined)\.(\w+)')) {
        $sub = if ($m.Groups[1].Value -eq 'Outlined') { 'outlined' } else { 'automirrored/outlined' }
        $used["$sub/$($m.Groups[2].Value)"] = $true
    }
}
if ($used.Count -eq 0) { throw 'Keine Icons gefunden.' }

function Convert-Source([string]$text) {
    $text = $text.Replace("package $fromPkg", "package $toPkg").Replace("import $fromPkg.", "import $toPkg.")
    # Windows-Zeilenenden vermeiden, damit Git keine Scheinaenderungen meldet.
    return $text.Replace("`r`n", "`n")
}

function Write-Utf8([string]$path, [string]$text) {
    New-Item -ItemType Directory -Force -Path (Split-Path $path) | Out-Null
    [IO.File]::WriteAllText($path, $text, (New-Object Text.UTF8Encoding($false)))
}

# Alte Kopien entfernen, damit nicht mehr benutzte Icons verschwinden.
if (Test-Path $target) { Remove-Item $target -Recurse -Force }

$found = @{}
foreach ($jarPath in $jars) {
    $zip = [IO.Compression.ZipFile]::OpenRead($jarPath)
    try {
        foreach ($entry in $zip.Entries) {
            $name = $entry.FullName
            $isIconsKt = $name -eq 'commonMain/androidx/compose/material/icons/Icons.kt'
            $key = $null
            if ($name -match '^commonMain/androidx/compose/material/icons/(outlined|automirrored/outlined)/(\w+)\.kt$') {
                $key = "$($Matches[1])/$($Matches[2])"
            }
            if (-not $isIconsKt -and (-not $key -or -not $used.ContainsKey($key))) { continue }
            $reader = New-Object IO.StreamReader($entry.Open())
            try { $text = Convert-Source $reader.ReadToEnd() } finally { $reader.Dispose() }
            $relative = if ($isIconsKt) { 'Icons.kt' } else { "$key.kt" }
            Write-Utf8 (Join-Path $target $relative.Replace('/', '\')) $text
            if ($key) { $found[$key] = $true }
        }
    } finally {
        $zip.Dispose()
    }
}

$missing = $used.Keys | Where-Object { -not $found.ContainsKey($_) }
if ($missing) { throw "Nicht gefunden: $($missing -join ', ')" }
Write-Output "$($found.Count) Icons nach $target uebernommen."
