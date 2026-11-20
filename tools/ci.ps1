# Локальный «CI»: те же проверки, что в GitHub Actions, одной командой.
#
#   .\tools\ci.ps1            # все проверки
#   .\tools\ci.ps1 -Quick     # без cargo-deny (медленный, качает advisory-db)
#   .\tools\ci.ps1 -Strict    # предупреждения валидатора = ошибка
#
# Код возврата 0 — всё зелено; 1 — есть упавший шаг (имя печатается в конце).
#
# Особенность: `cargo deny check` обновляет advisory-базу из сети. Сетевой сбой
# выглядит как «deny упал», хотя код в порядке, поэтому этот шаг повторяется
# один раз, а при ошибке печатается хвост вывода для диагноза.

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
$interesting = '^test result:|^advisories ok|^error\[|^ок:|^ERROR |^WARN  |^провалено'

function Step {
    param(
        [string]$Name,
        [scriptblock]$Action,
        [switch]$Retry
    )
    Write-Host "`n=== $Name ===" -ForegroundColor Cyan
    $started = Get-Date
    $log = Join-Path $env:TEMP ("ci-" + ([guid]::NewGuid().ToString('N')) + ".log")

    & $Action *> $log
    $code = $LASTEXITCODE

    if ($code -ne 0 -and $Retry) {
        Write-Host '  повтор шага (возможен сетевой сбой при обновлении advisory-db)' -ForegroundColor Yellow
        & $Action *> $log
        $code = $LASTEXITCODE
    }

    if (Test-Path $log) {
        Get-Content $log -ErrorAction SilentlyContinue |
            Select-String -Pattern $interesting -CaseSensitive |
            ForEach-Object { $_.Line }
        if ($code -ne 0) {
            Write-Host '  --- хвост вывода ---' -ForegroundColor DarkGray
            Get-Content $log | Select-Object -Last 12 | ForEach-Object { Write-Host "  $_" -ForegroundColor DarkGray }
        }
        Remove-Item $log -ErrorAction SilentlyContinue
    }

    $elapsed = [math]::Round(((Get-Date) - $started).TotalSeconds, 1)
    $results.Add([pscustomobject]@{ Step = $Name; Code = $code; Seconds = $elapsed })
    if ($code -ne 0) { Write-Host "  FAILED: $Name (exit $code)" -ForegroundColor Red }
}

Step 'cargo fmt --check' {
    cargo fmt --all -- --check
}

Step 'cargo clippy -D warnings' {
    cargo clippy --workspace --all-targets --all-features -- -D warnings
}

Step 'cargo test' {
    cargo test --workspace
}

if (-not $Quick) {
    Step 'cargo deny check' -Retry {
        cargo deny check
    }
}

Step 'validate configs' {
    $arguments = @('tools\validate-configs.py')
    if ($Strict) { $arguments += '--strict' }
    & $python @arguments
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
