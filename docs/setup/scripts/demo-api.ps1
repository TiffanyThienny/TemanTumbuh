<#
.SYNOPSIS
  Starts (or only checks) the TemanTumbuh DEMO API: PostgreSQL temantumbuh_demo, MongoDB temantumbuh_demo,
  storage .tools\devstorage-demo, a separate Redis index, no FCM. Midtrans only with -MidtransSandbox
  (Sandbox keys only, TT-029); without it no payment provider is configured. TT-025, M-03/M-04.

.DESCRIPTION
  Fail-closed. Every variable the API reads for data placement is set explicitly in this script's own
  process (powershell -File starts a new process, so nothing leaks into your shell), then read back and
  compared with the expected values before anything starts. The API's own defaults (MONGO_DB=temantumbuh,
  STORAGE_DIR=.\storage, empty REDIS_URL) can therefore never apply to the demo API.
  The primary API and its configuration are not touched.

  -Check prints the resolved configuration and runs the same validation, then exits without starting
  anything and without connecting to any database. Use it first.

  -MidtransSandbox (TT-029) configures Midtrans SANDBOX for the demo API. The keys are taken from
  TT_DEMO_MIDTRANS_SERVER_KEY / TT_DEMO_MIDTRANS_CLIENT_KEY in your own shell, or asked for with a hidden
  prompt when those are empty. They are never written to a file and never printed. The server key must
  start with SB-Mid-server- and the client key with SB-Mid-client-; MIDTRANS_IS_PRODUCTION is always false.
  No notification URL is set (no public tunnel): payment status is confirmed by the backend's Get Status
  re-check ("Periksa Status" / POST /orders/{id}/refresh-status, and the reconciliation worker with -Workers).

.EXAMPLE
  powershell -File docs\setup\scripts\demo-api.ps1 -Check
  powershell -File docs\setup\scripts\demo-api.ps1            # starts the demo API on 127.0.0.1:8081
  powershell -File docs\setup\scripts\demo-api.ps1 -MidtransSandbox   # same, with Midtrans Sandbox
#>
param(
    [int]$Port = 8081,        # demo API port; 8080 is the primary API and is refused
    [int]$RedisDb = 1,        # Redis index for the demo API; 0 is the primary API's index and is refused
    [int]$PgPort = 5432,      # devstack PostgreSQL
    [switch]$Workers,         # background workers are OFF by default so the demo data set stays stable for QA
    [switch]$Check,           # validate and print only; start nothing
    [switch]$MidtransSandbox, # TT-029: configure Midtrans SANDBOX (keys from TT_DEMO_MIDTRANS_* or a hidden prompt)
    [switch]$Smtp             # TT-034: configure SMTP for email verification (TT_DEMO_SMTP_* or prompts; password hidden)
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
               'MIDTRANS_FINISH_URL','FCM_CREDENTIALS_FILE','FCM_PROJECT_ID','SEED_PASSWORD','BFF_SHARED_SECRET',
               'SMTP_HOST','SMTP_PORT','SMTP_USERNAME','SMTP_PASSWORD','SMTP_FROM'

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

# Port must be free (a running primary or second demo API is not replaced). Checked before any key prompt.
$busy = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
if ($busy) { Stop-Refused "port $Port is already in use (PID $($busy[0].OwningProcess)); stop that process first (Ctrl+C in its window, or Stop-Process -Id $($busy[0].OwningProcess))" }

# ---- Optional Midtrans SANDBOX (TT-029). Values are never printed. ---------------------------------------
$midtrans = 'not configured (start with -MidtransSandbox to enable the Sandbox)'
if ($MidtransSandbox) {
    $server = $env:TT_DEMO_MIDTRANS_SERVER_KEY
    $client = $env:TT_DEMO_MIDTRANS_CLIENT_KEY
    if (-not $server) {
        $sec = Read-Host -AsSecureString 'Midtrans SANDBOX server key (SB-Mid-server-...; input hidden)'
        $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
        $server = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr); $sec.Dispose()
    }
    if (-not $client) { $client = Read-Host 'Midtrans SANDBOX client key (SB-Mid-client-...)' }
    $server = "$server".Trim(); $client = "$client".Trim()
    if (-not $server.StartsWith('SB-Mid-server-')) { Stop-Refused 'the server key is not a Midtrans SANDBOX key (must start with SB-Mid-server-); production keys are never used here' }
    if (-not $client.StartsWith('SB-Mid-client-')) { Stop-Refused 'the client key is not a Midtrans SANDBOX key (must start with SB-Mid-client-)' }
    Remove-Item Env:TT_DEMO_MIDTRANS_SERVER_KEY, Env:TT_DEMO_MIDTRANS_CLIENT_KEY -ErrorAction SilentlyContinue
    $env:MIDTRANS_SERVER_KEY = $server
    $env:MIDTRANS_CLIENT_KEY = $client
    $env:MIDTRANS_IS_PRODUCTION = 'false'
    Remove-Variable server, client
    $midtrans = 'SANDBOX (keys set, not shown; MIDTRANS_IS_PRODUCTION=false; no notification URL)'
}
# ---- Optional SMTP for email verification (TT-034). The password is never printed. ----------------------
$email = 'not configured (start with -Smtp to send verification codes; parent registration answers 503 without it)'
if ($Smtp) {
    $h = if ($env:TT_DEMO_SMTP_HOST) { $env:TT_DEMO_SMTP_HOST } else { Read-Host 'SMTP host (e.g. smtp.gmail.com)' }
    $p = if ($env:TT_DEMO_SMTP_PORT) { $env:TT_DEMO_SMTP_PORT } else { Read-Host 'SMTP port (587 STARTTLS or 465 TLS)' }
    $u = if ($env:TT_DEMO_SMTP_USERNAME) { $env:TT_DEMO_SMTP_USERNAME } else { Read-Host 'SMTP username' }
    $f = if ($env:TT_DEMO_SMTP_FROM) { $env:TT_DEMO_SMTP_FROM } else { Read-Host 'From address (e.g. TemanTumbuh <you@example.com>)' }
    $pw = $env:TT_DEMO_SMTP_PASSWORD
    if (-not $pw) {
        $sec = Read-Host -AsSecureString 'SMTP password / app password (input hidden)'
        $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
        $pw = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr); $sec.Dispose()
    }
    $h = "$h".Trim(); $p = "$p".Trim(); $u = "$u".Trim(); $f = "$f".Trim()
    if (-not $h -or -not $f) { Stop-Refused 'SMTP host and From address are required with -Smtp' }
    if ($p -notin '587','465') { Stop-Refused "SMTP port must be 587 or 465 (got '$p')" }
    Remove-Item Env:TT_DEMO_SMTP_HOST, Env:TT_DEMO_SMTP_PORT, Env:TT_DEMO_SMTP_USERNAME, Env:TT_DEMO_SMTP_PASSWORD, Env:TT_DEMO_SMTP_FROM -ErrorAction SilentlyContinue
    $env:SMTP_HOST = $h; $env:SMTP_PORT = $p; $env:SMTP_USERNAME = $u; $env:SMTP_PASSWORD = $pw; $env:SMTP_FROM = $f
    Remove-Variable pw
    $email = "SMTP $h`:$p (password set, not shown)"
}
if ($env:DATABASE_URL -notmatch "/$DemoDb\?") { Stop-Refused 'DATABASE_URL does not name temantumbuh_demo' }
if ($env:MONGO_DB -ne $DemoMongo) { Stop-Refused 'MONGO_DB is not temantumbuh_demo' }
if ($env:REDIS_URL -notmatch "/$RedisDb$") { Stop-Refused 'REDIS_URL has no explicit demo index' }

Write-Host '== TemanTumbuh DEMO API configuration ==' -ForegroundColor Yellow
foreach ($k in $expected.Keys) {
    $shown = if ($k -eq 'DATABASE_URL') { $expected[$k] -replace '//[^@]+@', '//***@' } else { $expected[$k] }
    '{0,-16} {1}' -f $k, $shown
}
'{0,-16} {1}' -f 'unset', (($mustBeUnset | Where-Object { -not ($MidtransSandbox -and $_ -in 'MIDTRANS_SERVER_KEY','MIDTRANS_CLIENT_KEY','MIDTRANS_IS_PRODUCTION') -and -not ($Smtp -and $_ -like 'SMTP_*') }) -join ', ')
'{0,-16} {1}' -f 'midtrans', $midtrans
'{0,-16} {1}' -f 'email', $email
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
