# Local RLS test runner.
#
# Creates a throwaway database, applies the Supabase migrations, runs the
# plain-SQL assertions, and drops the database. Used when Docker/Supabase CLI
# is unavailable. In CI the same policies are covered by `supabase test db`.
#
#   pwsh tools/test-rls.ps1
#   pwsh tools/test-rls.ps1 -Keep   # keep the database for inspection

param(
    [switch]$Keep
)

# psql writes NOTICE messages to stderr; do not let PowerShell treat them as
# terminating errors. Exit codes are checked explicitly.
$ErrorActionPreference = 'Continue'
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass -Force | Out-Null
if (Test-Path 'E:\toolchains\env.ps1') { . 'E:\toolchains\env.ps1' }

$repo = Split-Path $PSScriptRoot -Parent
Set-Location $repo

if (-not $env:DATABASE_URL) {
    throw 'DATABASE_URL is not set. Run E:\toolchains\env.ps1 first.'
}

$base = $env:DATABASE_URL
$adminUrl = $base -replace '/[^/]+$', '/postgres'
$testUrl = $base -replace '/[^/]+$', '/cipher_rls_test'
$dbName = 'cipher_rls_test'

function Invoke-Psql {
    param([string]$Url, [string]$File)
    & psql $Url -v ON_ERROR_STOP=1 -q -f $File
    if ($LASTEXITCODE -ne 0) { throw "psql failed: $File" }
}

Write-Host '=== create scratch database ===' -ForegroundColor Cyan
& psql $adminUrl -v ON_ERROR_STOP=1 -q -c "drop database if exists $dbName with (force);"
if ($LASTEXITCODE -ne 0) { throw 'could not drop the scratch database' }
& psql $adminUrl -v ON_ERROR_STOP=1 -q -c "create database $dbName;"
if ($LASTEXITCODE -ne 0) { throw 'could not create the scratch database' }

try {
    Write-Host '=== bootstrap Supabase stubs ===' -ForegroundColor Cyan
    Invoke-Psql $testUrl 'supabase/tests/local/00_bootstrap.sql'

    Write-Host '=== apply migrations ===' -ForegroundColor Cyan
    Get-ChildItem 'supabase/migrations/*.sql' |
        Sort-Object Name |
        ForEach-Object {
            Write-Host "  $($_.Name)"
            Invoke-Psql $testUrl $_.FullName
        }

    Write-Host '=== RLS assertions ===' -ForegroundColor Cyan
    Invoke-Psql $testUrl 'supabase/tests/local/10_assertions.sql'
}
catch {
    Write-Host "RLS tests failed: $_" -ForegroundColor Red
    exit 1
}
finally {
    if ($Keep) {
        Write-Host "kept database: $dbName" -ForegroundColor Yellow
    }
    else {
        & psql $adminUrl -v ON_ERROR_STOP=1 -q -c "drop database if exists $dbName with (force);" | Out-Null
    }
}

Write-Host 'RLS tests passed' -ForegroundColor Green
