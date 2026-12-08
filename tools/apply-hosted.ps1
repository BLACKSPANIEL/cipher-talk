# Applies the hosted Supabase migrations through the IPv4 pooler.
#
# The direct database host is IPv6-only, so we use the Supavisor pooler.
# The password is read from the environment and never written to disk.
#
#   $env:SUPABASE_DB_PASSWORD = '...'
#   pwsh tools/apply-hosted.ps1
#
# Optional overrides:
#   SUPABASE_DB_HOST  (default aws-1-eu-central-1.pooler.supabase.com)
#   SUPABASE_DB_USER  (default postgres.xaxqaubpqotzijdmfeol)
#   SUPABASE_DB_NAME  (default postgres)
#   SUPABASE_MIGRATION_FILE (default supabase/migrations/20261207000000_updates_admin_security.sql)

$ErrorActionPreference = 'Stop'
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass -Force | Out-Null
if (Test-Path 'E:\toolchains\env.ps1') { . 'E:\toolchains\env.ps1' }

$repo = Split-Path $PSScriptRoot -Parent
Set-Location $repo

$password = $env:SUPABASE_DB_PASSWORD
if (-not $password) {
    throw 'SUPABASE_DB_PASSWORD is not set.'
}

$hostName = if ($env:SUPABASE_DB_HOST) { $env:SUPABASE_DB_HOST } else { 'aws-1-eu-central-1.pooler.supabase.com' }
$user = if ($env:SUPABASE_DB_USER) { $env:SUPABASE_DB_USER } else { 'postgres.xaxqaubpqotzijdmfeol' }
$dbName = if ($env:SUPABASE_DB_NAME) { $env:SUPABASE_DB_NAME } else { 'postgres' }
$file = if ($env:SUPABASE_MIGRATION_FILE) { $env:SUPABASE_MIGRATION_FILE } else { 'supabase/migrations/20261207000000_updates_admin_security.sql' }

if (-not (Test-Path $file)) {
    throw "Migration file not found: $file"
}

$encoded = [System.Uri]::EscapeDataString($password)
$url = "postgresql://${user}:${encoded}@${hostName}:5432/${dbName}?sslmode=require&connect_timeout=15"

Write-Host "=== applying $file ===" -ForegroundColor Cyan
& psql $url -v ON_ERROR_STOP=1 -q -f $file
if ($LASTEXITCODE -ne 0) {
    throw "psql failed with exit code $LASTEXITCODE"
}

Write-Host '=== verifying ===' -ForegroundColor Cyan
& psql $url -v ON_ERROR_STOP=1 -tAc @"
select format(
    'user_reports=%s newsletter=%s check_version=%s system_settings=%s audit_logs=%s severity_col=%s banned_col=%s',
    to_regclass('public.user_reports') is not null,
    to_regclass('public.newsletter_subscribers') is not null,
    exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
            where n.nspname = 'public' and p.proname = 'check_version'),
    to_regclass('public.system_settings') is not null,
    to_regclass('public.audit_logs') is not null,
    exists (select 1 from information_schema.columns
            where table_schema = 'public' and table_name = 'announcements'
              and column_name = 'severity'),
    exists (select 1 from information_schema.columns
            where table_schema = 'public' and table_name = 'profiles'
              and column_name = 'is_banned')
);
"@
if ($LASTEXITCODE -ne 0) {
    throw "verification failed with exit code $LASTEXITCODE"
}

Write-Host 'Hosted migrations applied' -ForegroundColor Green
