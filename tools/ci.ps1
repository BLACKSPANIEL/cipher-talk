# Локальный «CI»: те же проверки, что в GitHub Actions, одной командой.
#
#   .\tools\ci.ps1            # все проверки
#   .\tools\ci.ps1 -Quick     # без cargo-deny (медленный, качает advisory-db)
#   .\tools\ci.ps1 -Strict    # предупреждения валидатора = ошибка
#
# Код возврата 0 — всё зелено; 1 — есть упавший шаг (имя печатается в конце).

param(
    [switch]$Quick,
    [switch]$Strict
)

$ErrorActionPreference = 'Continue'
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass -Force | Out-Null
if (Test-Path 'E:\toolchains\env.ps1') { . 'E:\toolchains\env.ps1' }

$repo = Split-Path $PSScriptRoot -Parent
Set-Location $repo

$env:PYTHONPATH = 'E:\toolchains\pylib'
$env:PYTHONIOENCODING = 'utf-8'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

$python = 'C:\Users\seryu\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\python\python.exe'
if (-not (Test-Path $python)) { $python = 'python' }

$results = [System.Collections.Generic.List[object]]::new()

function Step {
    param([string]$Name, [scriptblock]$Action)
    Write-Host "`n=== $Name ===" -ForegroundColor Cyan
    $started = Get-Date
    & $Action
    $code = $LASTEXITCODE
    $elapsed = [math]::Round(((Get-Date) - $started).TotalSeconds, 1)
    $results.Add([pscustomobject]@{ Step = $Name; Code = $code; Seconds = $elapsed })
    if ($code -ne 0) { Write-Host "FAILED: $Name (exit $code)" -ForegroundColor Red }
}

Step 'cargo fmt --check' {
    cargo fmt --all -- --check
    $global:LASTEXITCODE = $LASTEXITCODE
}

Step 'cargo clippy -D warnings' {
    cargo clippy --workspace --all-targets --all-features -- -D warnings
}

Step 'cargo test' {
    $out = cargo test --workspace 2>&1
    $out | Select-String -Pattern 'test result:|FAILED|error\[' | ForEach-Object { $_.Line }
}

if (-not $Quick) {
    Step 'cargo deny check' {
        cargo deny check 2>&1 | Select-String -Pattern 'advisories|bans|licenses|sources|error\[' | ForEach-Object { $_.Line }
    }
}

Step 'validate configs' {
    $args = @('tools\validate-configs.py')
    if ($Strict) { $args += '--strict' }
    & $python @args
}

Write-Host "`n=== итог ===" -ForegroundColor Cyan
$results | ForEach-Object {
    $mark = if ($_.Code -eq 0) { 'OK  ' } else { 'FAIL' }
    $color = if ($_.Code -eq 0) { 'Green' } else { 'Red' }
    Write-Host ("{0} {1,-28} {2,6}s" -f $mark, $_.Step, $_.Seconds) -ForegroundColor $color
}

$failed = @($results | Where-Object { $_.Code -ne 0 })
if ($failed.Count -gt 0) {
    Write-Host ("`nпровалено шагов: {0}" -f $failed.Count) -ForegroundColor Red
    exit 1
}
Write-Host "`nвсе проверки прошли" -ForegroundColor Green
exit 0
