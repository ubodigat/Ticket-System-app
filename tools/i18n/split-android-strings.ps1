# Einmalige Migration: Android-strings.xml -> Compose-Multiplatform-Ressourcen (:shared/composeResources).
# - Platzhalter %s/%d werden zu %1$s/%2$d (Compose-Ressourcen kennen nur nummerierte Platzhalter).
# - \' und \" werden zu ' und " (in Compose-Ressourcen nicht noetig).
# - Nur fuer das Betriebssystem benoetigte Texte (Launcher-Name, Benachrichtigung, Biometrie-Dialog, MDM-Beschreibungen)
#   bleiben zusaetzlich in app/src/main/res.

$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$androidOnly = @('app_name', 'lock_prompt_title', 'timer_notification_channel', 'timer_notification_title',
    'timer_notification_body', 'mdm_server_url', 'mdm_server_name', 'mdm_cert_pin', 'mdm_require_app_lock',
    'mdm_block_screenshots', 'mdm_allow_additional_servers')

function Convert-Text([string]$value) {
    $script:n = 0
    $value = [regex]::Replace($value, '%(\d+\$)?([sd])', {
        param($m)
        $script:n++
        if ($m.Groups[1].Success) { $m.Value } else { "%$($script:n)`$$($m.Groups[2].Value)" }
    })
    return $value.Replace("\'", "'").Replace('\"', '"')
}

function Write-Utf8([string]$path, [string]$text) {
    New-Item -ItemType Directory -Force -Path (Split-Path $path) | Out-Null
    [IO.File]::WriteAllText($path, $text.Replace("`r`n", "`n"), (New-Object Text.UTF8Encoding($false)))
}

foreach ($qualifier in @('values', 'values-de')) {
    $source = Join-Path $root "app\src\main\res\$qualifier\strings.xml"
    [xml]$xml = Get-Content $source -Raw -Encoding UTF8
    $shared = New-Object Text.StringBuilder
    $android = New-Object Text.StringBuilder
    [void]$shared.Append("<?xml version=`"1.0`" encoding=`"utf-8`"?>`n<resources>`n")
    [void]$android.Append("<?xml version=`"1.0`" encoding=`"utf-8`"?>`n<!-- Nur Texte, die Android selbst anzeigt. Alle UI-Texte: shared/src/commonMain/composeResources. -->`n<resources>`n")
    foreach ($node in $xml.resources.ChildNodes) {
        if ($node.NodeType -ne 'Element') { continue }
        $name = $node.GetAttribute('name')
        if ($androidOnly -contains $name) { [void]$android.Append("    $($node.OuterXml)`n") }
        if ($name -like 'mdm_*' -or $name -in @('timer_notification_channel', 'lock_prompt_title')) { continue }
        $copy = $node.Clone()
        $copy.RemoveAttribute('translatable')
        if ($copy.LocalName -eq 'string') {
            $copy.InnerXml = Convert-Text $copy.InnerXml
        } else {
            foreach ($item in $copy.ChildNodes) { if ($item.NodeType -eq 'Element') { $item.InnerXml = Convert-Text $item.InnerXml } }
        }
        [void]$shared.Append("    $($copy.OuterXml)`n")
    }
    [void]$shared.Append("</resources>`n")
    [void]$android.Append("</resources>`n")
    Write-Utf8 (Join-Path $root "shared\src\commonMain\composeResources\$qualifier\strings.xml") $shared.ToString()
    Write-Utf8 $source $android.ToString()
}
Write-Output 'Strings aufgeteilt.'
