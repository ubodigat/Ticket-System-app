# Einmalige, mechanische Umstellung der nach :shared verschobenen Bildschirme:
# Android-Ressourcen (R.*) -> Compose-Ressourcen (Res.*), androidx-Icons -> eigene Icon-Quellen.
# Plattformspezifisches (java.time, Uri, Intents ...) wird danach von Hand portiert.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$src = Join-Path $root 'shared/src/commonMain/kotlin/com/ubodigat/ticketsystem'

$files = Get-ChildItem -Path $src -Recurse -Filter *.kt |
    Where-Object { $_.FullName -notmatch '[\\/]shared[\\/]icons[\\/]' }

$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($file in $files) {
    $text = [System.IO.File]::ReadAllText($file.FullName)
    $orig = $text
    $text = $text.Replace('import androidx.compose.material.icons.', 'import com.ubodigat.ticketsystem.shared.icons.')
    $text = $text.Replace('import androidx.compose.ui.res.stringResource', 'import org.jetbrains.compose.resources.stringResource')
    $text = $text.Replace('import androidx.compose.ui.res.pluralStringResource', 'import org.jetbrains.compose.resources.pluralStringResource')
    $text = $text.Replace('import androidx.compose.ui.res.painterResource', 'import org.jetbrains.compose.resources.painterResource')
    $text = [regex]::Replace($text, '(?m)^import com\.ubodigat\.ticketsystem\.R\r?\n', "import com.ubodigat.ticketsystem.shared.resources.*`n")
    $text = [regex]::Replace($text, '\bR\.(string|plurals|drawable)\.', 'Res.$1.')
    if ($text -ne $orig) {
        [System.IO.File]::WriteAllText($file.FullName, $text, $utf8)
        Write-Host "angepasst: $($file.FullName.Substring($root.Length + 1))"
    }
}
