# Copies the current Android preview APK into the static site, refreshes
# releases.json and updates the no-JS fallback values in both landing pages.
#
#   pwsh apps/site/sync-release.ps1
#   pwsh apps/site/sync-release.ps1 -Rebuild
#   pwsh apps/site/sync-release.ps1 -Apk path\to\app.apk -Version 0.2.0-preview

param(
    [string]$Apk = '',
    [string]$Version = '0.1.0-preview',
    [switch]$Rebuild
)

$ErrorActionPreference = 'Stop'
$site = $PSScriptRoot
$repo = (Resolve-Path (Join-Path $site '..\..')).Path

if ($Rebuild) {
    & (Join-Path $repo 'apps\android\preview\build.ps1')
    if ($LASTEXITCODE -ne 0) { throw 'APK build failed' }
}

if (-not $Apk) { $Apk = Join-Path $repo 'dist\cipher-talk-preview.apk' }
if (-not (Test-Path $Apk)) {
    throw "APK not found: $Apk. Build it first or pass -Rebuild."
}

$downloads = Join-Path $site 'downloads'
New-Item -ItemType Directory -Force $downloads | Out-Null
$target = Join-Path $downloads 'cipher-talk-preview.apk'
Copy-Item -LiteralPath $Apk -Destination $target -Force

$size = (Get-Item -LiteralPath $target).Length
$sha = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash.ToUpperInvariant()

$manifest = [ordered]@{
    android = [ordered]@{
        version  = $Version
        file     = 'downloads/cipher-talk-preview.apk'
        size     = $size
        sha256   = $sha
        minSdk   = 26
        released = (Get-Date -Format 'yyyy-MM-dd')
    }
}
$json = ($manifest | ConvertTo-Json -Depth 5) + "`n"
[System.IO.File]::WriteAllText(
    (Join-Path $site 'releases.json'),
    $json,
    [System.Text.UTF8Encoding]::new($false)
)

function Format-Size {
    param([long]$Bytes, [string]$Language)
    $mbRu = "$([char]0x041C)$([char]0x0411)"
    $kbRu = "$([char]0x041A)$([char]0x0411)"
    if ($Bytes -ge 1MB) {
        $value = [math]::Round($Bytes / 1MB, 1)
        if ($Language -eq 'ru') { $value = $value.ToString().Replace('.', ',') }
        $unit = if ($Language -eq 'ru') { $mbRu } else { 'MB' }
        return "$value $unit"
    }
    $unit = if ($Language -eq 'ru') { $kbRu } else { 'KB' }
    return "$([math]::Round($Bytes / 1KB)) $unit"
}

function Update-Landing {
    param([string]$Path, [string]$SizeText)

    $text = Get-Content -LiteralPath $Path -Raw -Encoding UTF8
    $text = [regex]::Replace($text, '(data-release-version>)[^<]+', '${1}' + $Version)
    $text = [regex]::Replace($text, '(data-release-size>)[^<]+', '${1}' + $SizeText)
    $text = [regex]::Replace($text, '(data-release-sha>)[0-9A-Fa-f]{64}', '${1}' + $sha)
    $text = [regex]::Replace($text, '(data-copy=")[0-9A-Fa-f]{64}', '${1}' + $sha)
    [System.IO.File]::WriteAllText($Path, $text, [System.Text.UTF8Encoding]::new($false))
}

Update-Landing (Join-Path $site 'index.html') (Format-Size $size 'ru')
Update-Landing (Join-Path $site 'en\index.html') (Format-Size $size 'en')

Write-Host "APK:      $target" -ForegroundColor Green
Write-Host "Version:  $Version"
Write-Host "Size:     $size bytes"
Write-Host "SHA-256:  $sha"
