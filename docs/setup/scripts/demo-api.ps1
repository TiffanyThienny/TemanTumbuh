<#
.SYNOPSIS
  Starts (or only checks) the TemanTumbuh DEMO API: PostgreSQL temantumbuh_demo, MongoDB temantumbuh_demo,
  storage .tools\devstorage-demo, a separate Redis index, no Midtrans, no FCM. TT-025, M-03/M-04.

.DESCRIPTION
  Fail-closed. Every variable the API reads for data placement is set explicitly in this script's own
  process (powershell -File starts a new process, so nothing leaks into your shell), then read back and
  compared with the expected values before anything starts. The API's own defaults (MONGO_DB=temantumbuh,
  STORAGE_DIR=.\storage, empty REDIS_URL) can therefore never apply to the demo API.
  The primary API and its configuration are not touched.

  -Check prints the resolved configuration and runs the same validation, then exits without starting
  anything and without connecting to any database. Use it first.

.EXAMPLE
  powershell -File docs\setup\scripts\demo-api.ps1 -Check
  powershell -File docs\setup\scripts\demo-api.ps1            # starts the demo API on 127.0.0.1:8081
#>
param(
    [int]$Port = 8081,        # demo API port; 8080 is the primary API and is refused
    [int]$RedisDb = 1,        # Redis index for the demo API; 0 is the primary API's index and is refused
    [int]$PgPort = 5432,      # devstack PostgreSQL
    [switch]$Workers,         # background workers are OFF by default so the demo data set stays stable for QA
    [switch]$Check            # validate and print only; start nothing
)
$ErrorActionPreference = 'Stop'

function Stop-Refused([string]$why) { Write-Host "REFUSED: $why" -ForegroundColor Red; exit 3 }

# ---- Fixed demo targets (never parameters) -------------------------------------------------------------
$DemoDb    = 'temantumbuh_demo'
$DemoMongo = 'temantumbuh_demo'
$Root      = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path      # repository root (docs\setup\scripts -> root)
$Backend   = Join-Path $Root 'backend'
$Storage   = Join-Path $Root '.tools\devstorage-demo'
$MainStore = Join-Path $Root '.tools\devstorage-local'

if (-not (Test-Path (Join-Path $Backend 'go.mod'))) { Stop-Refused "backend\go.mod not found under $Root" }
if ($Port -eq 8080) { Stop-Refused 'port 8080 belongs to the primary API; use another port (default 8081)' }
if ($Port -lt 1024 -or $Port -gt 65535) { Stop-Refused "port $Port is out of range" }
if ($RedisDb -le 0 -or $RedisDb -gt 15) { Stop-Refused "Redis index $RedisDb is not allowed (use 1..15; 0 is the primary API's)" }
# Storage: exactly .tools\devstorage-demo, never the primary storage, no reparse point (junction/symlink).
$full = [IO.Path]::GetFullPath($Storage)
if ($full -ne [IO.Path]::GetFullPath((Join-Path $Root '.tools\devstorage-demo'))) { Stop-Refused "storage path resolved to $full" }
if ($full.StartsWith([IO.Path]::GetFullPath($MainStore), [StringComparison]::OrdinalIgnoreCase)) { Stop-Refused 'storage resolves inside .tools\devstorage-local' }
if (Test-Path $full) {
    $item = Get-Item $full -Force
    if (-not $item.PSIsContainer) { Stop-Refused "$full exists and is not a folder" }
    if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { Stop-Refused "$full is a junction or symlink; refused" }
}

# ---- Environment for the demo API (this process only) ------------------------------------------------
$expected = [ordered]@{
    APP_ENV         = 'development'
    HTTP_ADDR       = "127.0.0.1:$Port"
    PUBLIC_BASE_URL = "http://localhost:$Port"
    DATABASE_URL    = "postgres://postgres:postgres@127.0.0.1:$PgPort/$DemoDb`?sslmode=disable"
    MONGO_URI       = 'mongodb://127.0.0.1:27017'
    MONGO_DB        = $DemoMongo
    REDIS_URL       = "redis://127.0.0.1:6379/$RedisDb"
    STORAGE_DIR     = $full
    WORKERS_ENABLED = $(if ($Workers) { 'true' } else { 'false' })
}
# Must be absent: no payment provider, no push, no email, no production flag, no inherited secrets.
$mustBeUnset = 'MIDTRANS_SERVER_KEY','MIDTRANS_CLIENT_KEY','MIDTRANS_IS_PRODUCTION','MIDTRANS_NOTIFICATION_URL',
               'MIDTRANS_FINISH_URL','FCM_CREDENTIALS_FILE','FCM_PROJECT_ID','SEED_PASSWORD','BFF_SHARED_SECRET'

foreach ($k in $expected.Keys) { Set-Item -Path "Env:$k" -Value $expected[$k] }
foreach ($k in $mustBeUnset)   { Remove-Item -Path "Env:$k" -ErrorAction SilentlyContinue }

# Read back and compare: a typo or an override must fail here, not inside the API.
foreach ($k in $expected.Keys) {
    $v = [Environment]::GetEnvironmentVariable($k, 'Process')
    if ($v -ne $expected[$k]) { Stop-Refused "$k is '$v', expected '$($expected[$k])'" }
}
foreach ($k in $mustBeUnset) {
    if ([Environment]::GetEnvironmentVariable($k, 'Process')) { Stop-Refused "$k must be unset for the demo API" }
}
if ($env:DATABASE_URL -notmatch "/$DemoDb\?") { Stop-Refused 'DATABASE_URL does not name temantumbuh_demo' }
if ($env:MONGO_DB -ne $DemoMongo) { Stop-Refused 'MONGO_DB is not temantumbuh_demo' }
if ($env:REDIS_URL -notmatch "/$RedisDb$") { Stop-Refused 'REDIS_URL has no explicit demo index' }

# Port must be free (a running primary or second demo API is not replaced).
$busy = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
if ($busy) { Stop-Refused "port $Port is already in use (PID $($busy[0].OwningProcess))" }

Write-Host '== TemanTumbuh DEMO API configuration ==' -ForegroundColor Yellow
foreach ($k in $expected.Keys) {
    $shown = if ($k -eq 'DATABASE_URL') { $expected[$k] -replace '//[^@]+@', '//***@' } else { $expected[$k] }
    '{0,-16} {1}' -f $k, $shown
}
'{0,-16} {1}' -f 'unset', ($mustBeUnset -join ', ')
'{0,-16} {1}' -f 'storage exists', (Test-Path $full)

if ($Check) {
    Write-Host 'CHECK ONLY: configuration valid; nothing started, no connection made.' -ForegroundColor Green
    exit 0
}

# A fresh random JWT secret per start (demo sessions do not survive a restart; that is intended).
$bytes = New-Object byte[] 48
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)

Write-Host "Starting the DEMO API on http://127.0.0.1:$Port (Ctrl+C stops it)" -ForegroundColor Yellow
Set-Location $Backend
go run ./cmd/api
exit $LASTEXITCODE
