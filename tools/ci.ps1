# Local CI: the same checks as GitHub Actions in one command.
#
#   .\tools\ci.ps1            # all checks
#   .\tools\ci.ps1 -Quick     # skip cargo-deny (slow, downloads advisory-db)
#   .\tools\ci.ps1 -Strict    # validator warnings become errors
#
# Exit code 0 — everything is green; 1 — at least one step failed.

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
$interesting = '^test result:|^advisories ok|^error\[|^ok:|^ERROR |^WARN  |^failed:|^RLS tests passed'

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
        Write-Host '  retrying (possible network failure while updating advisory-db)' -ForegroundColor Yellow
        & $Action *> $log
        $code = $LASTEXITCODE
    }

    if (Test-Path $log) {
        Get-Content $log -ErrorAction SilentlyContinue |
            Select-String -Pattern $interesting -CaseSensitive |
            ForEach-Object { $_.Line }
        if ($code -ne 0) {
            Write-Host '  --- tail ---' -ForegroundColor DarkGray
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

if ($env:DATABASE_URL -and (Get-Command psql -ErrorAction SilentlyContinue)) {
    Step 'RLS tests (local PostgreSQL)' {
        & .\tools\test-rls.ps1
    }
}
else {
    Write-Host "`n=== RLS tests skipped (DATABASE_URL or psql is unavailable) ===" -ForegroundColor Yellow
}

Write-Host "`n=== summary ===" -ForegroundColor Cyan
$results | ForEach-Object {
    $mark = if ($_.Code -eq 0) { 'OK  ' } else { 'FAIL' }
    $color = if ($_.Code -eq 0) { 'Green' } else { 'Red' }
    Write-Host ("{0} {1,-32} {2,6}s" -f $mark, $_.Step, $_.Seconds) -ForegroundColor $color
}

$failed = @($results | Where-Object { $_.Code -ne 0 })
if ($failed.Count -gt 0) {
    Write-Host ("`nfailed steps: {0}" -f $failed.Count) -ForegroundColor Red
    exit 1
}
Write-Host "`nall checks passed" -ForegroundColor Green
exit 0
