<#
.SYNOPSIS
  Runs a CLEAN TemanTumbuh server on this Windows laptop that an Android phone on the same Wi-Fi can use
  without a USB cable (human request 2026-12-09). The macOS twin is app-server.sh (same ports, same steps).

.DESCRIPTION
  Separate from everything else on this machine:
    PostgreSQL  embedded PostgreSQL 16 (backend/cmd/devstack) on 127.0.0.1:5434, data in .tools\app-server\pg
                database temantumbuh_dev_utf8 inside that new cluster (empty, then migrations + reference data)
    Redis       in-process (devstack) on 127.0.0.1:6380
    MongoDB     mongodb://127.0.0.1:27017, database temantumbuh_app (optional; without it learning sessions 503)
    Storage     .tools\app-server\storage
    API         0.0.0.0:8090 (reachable from the local network), APP_ENV=development, workers on
  The primary database (temantumbuh_utf8), the primary API (8080), the demo API (8081, temantumbuh_demo) and
  the existing devstack (5432/6379) are never touched.

  Email (parent sign-up needs a verification code): Brevo SMTP by default (-EmailProvider gmail for a Gmail
  App Password). Login and sender are asked for; the SMTP key / App Password is read with hidden input
  (or from TT_APP_SMTP_PASSWORD), never printed and never
  written to a file. Without it the server still starts, but parent sign-up answers 503 EMAIL_NOT_CONFIGURED.

  The JWT secret is generated once and kept in .tools\app-server\jwt.secret (gitignored, never printed) so
  logins survive a restart. Payments (Midtrans) are not configured here: checkout answers 503.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File docs\setup\scripts\app-server.ps1
  powershell -ExecutionPolicy Bypass -File docs\setup\scripts\app-server.ps1 -NoEmail
  powershell -ExecutionPolicy Bypass -File docs\setup\scripts\app-server.ps1 -MidtransSandbox

  Video Call consultations (TT-048, ADR 0025): when .tools\livekit\livekit-server.exe exists, a local LiveKit
  server is started on ${Ip}:7880 (signal), TCP 7881 and UDP 50000-50100 (media), with room auto-create off.
  Its API key secret is generated once into .tools\app-server\livekit.yaml (gitignored, never printed).
  -NoVideo skips it (video calls then answer 503 VIDEO_NOT_CONFIGURED).

  -MidtransSandbox: Midtrans SANDBOX only (server key SB-Mid-server-..., client key SB-Mid-client-...),
  MIDTRANS_IS_PRODUCTION=false, keys never printed or written. No notification URL (no public tunnel):
  the app's "Periksa Status" and the reconciliation worker confirm payments through the Status API.
#>
param(
    [switch]$NoEmail,         # start without SMTP (sign-up then answers 503)
    [ValidateSet('brevo', 'resend', 'gmail')][string]$EmailProvider = 'brevo',  # SMTP for the verification emails
    [switch]$MidtransSandbox, # Midtrans SANDBOX payments (keys typed hidden or from TT_APP_MIDTRANS_*; sandbox keys only)
    [switch]$NoVideo          # do not start the local LiveKit server (video calls answer 503)
)
$ErrorActionPreference = 'Stop'
function Stop-Refused([string]$why) { Write-Host "REFUSED: $why" -ForegroundColor Red; exit 3 }

$PgPort = 5434; $RedisAddr = '127.0.0.1:6380'; $ApiPort = 8090
$LkPort = 7880; $LkTcp = 7881; $LkUdpFrom = 50000; $LkUdpTo = 50100
$Db = 'temantumbuh_dev_utf8'; $MongoDb = 'temantumbuh_app'

$Root    = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path
$Backend = Join-Path $Root 'backend'
$Home_   = Join-Path $Root '.tools\app-server'
$Bin     = Join-Path $Home_ 'bin'
$Storage = Join-Path $Home_ 'storage'
$PgData  = Join-Path $Home_ 'pg'
$Secret  = Join-Path $Home_ 'jwt.secret'
if (-not (Test-Path (Join-Path $Backend 'go.mod'))) { Stop-Refused "backend\go.mod not found under $Root" }
if (-not (Get-Command go -ErrorAction SilentlyContinue)) { Stop-Refused 'Go is not installed (https://go.dev/dl/)' }

$LkExe = Join-Path $Root '.tools\livekit\livekit-server.exe'
$Video = (-not $NoVideo) -and (Test-Path $LkExe)
$ports = @($PgPort, 6380, $ApiPort); if ($Video) { $ports += $LkPort, $LkTcp }
foreach ($p in $ports) {
    $busy = Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue
    if ($busy) { Stop-Refused "port $p is already in use (PID $($busy[0].OwningProcess)); is the app server already running?" }
}
New-Item -ItemType Directory -Force $Bin, $Storage | Out-Null

# ---- LAN address the phone will use ---------------------------------------------------------------------
$cfg = Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } | Select-Object -First 1
if (-not $cfg) { Stop-Refused 'no network with a gateway found; connect this laptop to Wi-Fi (or to the phone hotspot) first' }
$Ip = ($cfg.IPv4Address | Select-Object -First 1).IPAddress
$netProfile = Get-NetConnectionProfile -InterfaceIndex $cfg.InterfaceIndex -ErrorAction SilentlyContinue
$netCat = $netProfile.NetworkCategory
$fw = Get-NetFirewallRule -DisplayName 'TemanTumbuh app server' -ErrorAction SilentlyContinue
$fwVideo = Get-NetFirewallRule -DisplayName 'TemanTumbuh video call' -ErrorAction SilentlyContinue
$adminCmds = @()
if ($netCat -eq 'Public') {
    Write-Host "This Wi-Fi ('$($netProfile.Name)') is marked Public: Windows blocks the phone from reaching this laptop." -ForegroundColor Yellow
    Write-Host 'Only make a network Private if you trust it (your home Wi-Fi or your own phone hotspot).' -ForegroundColor Yellow
    if ((Read-Host "Mark '$($netProfile.Name)' as Private? (y/N)") -match '^[yY]') {
        $adminCmds += "Set-NetConnectionProfile -InterfaceIndex $($cfg.InterfaceIndex) -NetworkCategory Private"
    }
}
if (-not $fw) {
    if ((Read-Host "Allow port $ApiPort through the Windows firewall on Private networks? (y/N)") -match '^[yY]') {
        $adminCmds += "New-NetFirewallRule -DisplayName 'TemanTumbuh app server' -Direction Inbound -Protocol TCP -LocalPort $ApiPort -Action Allow -Profile Private | Out-Null"
    }
}
if ($Video -and -not $fwVideo) {
    if ((Read-Host "Allow the video call server (TCP $LkPort,$LkTcp and UDP $LkUdpFrom-$LkUdpTo) on Private networks? (y/N)") -match '^[yY]') {
        $adminCmds += "New-NetFirewallRule -DisplayName 'TemanTumbuh video call' -Direction Inbound -Protocol TCP -LocalPort $LkPort,$LkTcp -Action Allow -Profile Private | Out-Null"
        $adminCmds += "New-NetFirewallRule -DisplayName 'TemanTumbuh video call' -Direction Inbound -Protocol UDP -LocalPort $LkUdpFrom-$LkUdpTo -Action Allow -Profile Private | Out-Null"
    }
}
if ($adminCmds.Count) {
    Write-Host 'Windows will ask for administrator permission (UAC)...' -ForegroundColor Yellow
    try {
        Start-Process powershell -Verb RunAs -Wait -ArgumentList @('-NoProfile', '-Command', ($adminCmds -join '; '))
    } catch { Write-Host "Not changed: $($_.Exception.Message)" -ForegroundColor Yellow }
    $netCat = (Get-NetConnectionProfile -InterfaceIndex $cfg.InterfaceIndex -ErrorAction SilentlyContinue).NetworkCategory
    $fw = Get-NetFirewallRule -DisplayName 'TemanTumbuh app server' -ErrorAction SilentlyContinue
}

# ---- Email: Brevo (default) or Gmail App Password -----------------------------------------------------
$email = 'not configured (parent sign-up answers 503)'
if (-not $NoEmail) {
    if ($EmailProvider -eq 'brevo') {
        Write-Host 'Email via Brevo: Brevo > SMTP & API > SMTP tab shows the SMTP login and lets you create an SMTP key.' -ForegroundColor Yellow
        $user = if ($env:TT_APP_SMTP_USERNAME) { $env:TT_APP_SMTP_USERNAME } else { Read-Host 'Brevo SMTP login (looks like xxxxxx@smtp-brevo.com)' }
        $from = if ($env:TT_APP_SMTP_FROM) { $env:TT_APP_SMTP_FROM } else { Read-Host 'Sender email (a sender verified in Brevo, e.g. the email you signed up with)' }
        $prompt = 'Brevo SMTP key (xsmtpsib-...; input hidden)'
        $hostName = 'smtp-relay.brevo.com'
    } elseif ($EmailProvider -eq 'resend') {
        # Without a verified domain Resend sends only from onboarding@resend.dev and only TO the email of
        # the Resend account owner: register the parent in the app with that same email.
        Write-Host 'Email via Resend: create an API key at resend.com > API Keys.' -ForegroundColor Yellow
        Write-Host 'Without your own domain, Resend delivers ONLY to the email of your Resend account: sign up the parent with that email.' -ForegroundColor Yellow
        $user = 'resend'
        $from = if ($env:TT_APP_SMTP_FROM) { $env:TT_APP_SMTP_FROM } else { 'onboarding@resend.dev' }
        $prompt = 'Resend API key (re_...; input hidden)'
        $hostName = 'smtp.resend.com'
    } else {
        $user = if ($env:TT_APP_SMTP_USERNAME) { $env:TT_APP_SMTP_USERNAME } else { Read-Host 'Gmail address that sends the verification emails' }
        $from = $user
        $prompt = 'Gmail App Password (16 letters; input hidden)'
        $hostName = 'smtp.gmail.com'
    }
    $pw = $env:TT_APP_SMTP_PASSWORD
    if (-not $pw) {
        $sec = Read-Host -AsSecureString $prompt
        $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
        $pw = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr); $sec.Dispose()
    }
    $user = "$user".Trim(); $from = "$from".Trim(); $pw = ("$pw" -replace '\s', '')
    if (-not $user -or -not $pw -or -not $from) { Stop-Refused 'SMTP login, sender and password/key are required (or start with -NoEmail)' }
    if ($from -notmatch '^[^@\s<>]+@[^@\s<>]+\.[^@\s<>]+$') { Stop-Refused "sender '$from' is not an email address" }
    Remove-Item Env:TT_APP_SMTP_USERNAME, Env:TT_APP_SMTP_PASSWORD, Env:TT_APP_SMTP_FROM -ErrorAction SilentlyContinue
    $env:SMTP_HOST = $hostName; $env:SMTP_PORT = '587'; $env:SMTP_USERNAME = $user
    $env:SMTP_PASSWORD = $pw; $env:SMTP_FROM = "TemanTumbuh <$from>"
    Remove-Variable pw
    $email = "$EmailProvider SMTP, sender $from (key set, not shown)"
}

# ---- Midtrans SANDBOX (optional). Keys are never printed. -----------------------------------------------
$payments = 'not configured (checkout answers 503; start with -MidtransSandbox)'
if ($MidtransSandbox) {
    $server = $env:TT_APP_MIDTRANS_SERVER_KEY
    $client = $env:TT_APP_MIDTRANS_CLIENT_KEY
    if (-not $server) {
        $sec = Read-Host -AsSecureString 'Midtrans SANDBOX server key (SB-Mid-server-...; input hidden)'
        $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
        $server = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr); $sec.Dispose()
    }
    if (-not $client) { $client = Read-Host 'Midtrans SANDBOX client key (SB-Mid-client-...)' }
    $server = "$server".Trim(); $client = "$client".Trim()
    if (-not $server.StartsWith('SB-Mid-server-')) { Stop-Refused 'not a Midtrans SANDBOX server key (must start with SB-Mid-server-); production keys are never used here' }
    if (-not $client.StartsWith('SB-Mid-client-')) { Stop-Refused 'not a Midtrans SANDBOX client key (must start with SB-Mid-client-)' }
    Remove-Item Env:TT_APP_MIDTRANS_SERVER_KEY, Env:TT_APP_MIDTRANS_CLIENT_KEY -ErrorAction SilentlyContinue
    $env:MIDTRANS_SERVER_KEY = $server; $env:MIDTRANS_CLIENT_KEY = $client; $env:MIDTRANS_IS_PRODUCTION = 'false'
    Remove-Variable server, client
    $payments = 'Midtrans SANDBOX (keys set, not shown; MIDTRANS_IS_PRODUCTION=false)'
}

# ---- Build once (a fixed .exe keeps the Windows firewall rule valid between starts) ----------------------
Write-Host 'Building the server...' -ForegroundColor Yellow
Push-Location $Backend
try {
    go build -o (Join-Path $Bin 'tt-devstack.exe') ./cmd/devstack; if ($LASTEXITCODE) { Stop-Refused 'build of devstack failed' }
    go build -o (Join-Path $Bin 'tt-seed.exe') ./cmd/seed;         if ($LASTEXITCODE) { Stop-Refused 'build of seed failed' }
    go build -o (Join-Path $Bin 'tt-api.exe') ./cmd/api;           if ($LASTEXITCODE) { Stop-Refused 'build of api failed' }
} finally { Pop-Location }

# ---- Database: separate embedded PostgreSQL + Redis -----------------------------------------------------
# Reuse a downloaded PostgreSQL package when one exists, so the first start works offline.
$cache = Join-Path $PgData 'pgcache'
if (-not (Test-Path $cache)) {
    $known = Get-ChildItem (Join-Path $Root '.tools') -Recurse -Filter 'embedded-postgres-binaries-windows-amd64-16*.txz' -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($known) { New-Item -ItemType Directory -Force $cache | Out-Null; Copy-Item $known.FullName $cache }
}
$stackLog = Join-Path $Home_ 'devstack.log'
$stack = Start-Process -FilePath (Join-Path $Bin 'tt-devstack.exe') -ArgumentList @('-pg-port', $PgPort, '-redis-addr', $RedisAddr, '-data', $PgData) `
    -RedirectStandardOutput $stackLog -RedirectStandardError "$stackLog.err" -PassThru -WindowStyle Hidden
try {
    Write-Host 'Starting the database (the first start takes a minute)...' -ForegroundColor Yellow
    $deadline = (Get-Date).AddMinutes(4)
    while (-not (Select-String -Path $stackLog -Pattern 'DATABASE_URL' -Quiet -ErrorAction SilentlyContinue)) {
        if ($stack.HasExited) { Get-Content "$stackLog.err" -ErrorAction SilentlyContinue | Select-Object -Last 5; Stop-Refused 'the database did not start (see .tools\app-server\devstack.log*)' }
        if ((Get-Date) -gt $deadline) { Stop-Refused 'the database did not start within 4 minutes' }
        Start-Sleep -Milliseconds 500
    }

    $env:APP_ENV         = 'development'
    $env:DATABASE_URL    = "postgres://postgres:postgres@127.0.0.1:$PgPort/$Db`?sslmode=disable"
    $env:REDIS_URL       = "redis://$RedisAddr/0"
    $env:MONGO_URI       = 'mongodb://127.0.0.1:27017'
    $env:MONGO_DB        = $MongoDb
    $env:STORAGE_DIR     = $Storage
    $env:HTTP_ADDR       = "0.0.0.0:$ApiPort"
    $env:PUBLIC_BASE_URL = "http://${Ip}:$ApiPort"
    $env:WORKERS_ENABLED = 'true'
    $clear = @('MIDTRANS_NOTIFICATION_URL','MIDTRANS_FINISH_URL','FCM_CREDENTIALS_FILE','FCM_PROJECT_ID','SEED_PASSWORD','BFF_SHARED_SECRET')
    if (-not $MidtransSandbox) { $clear += 'MIDTRANS_SERVER_KEY','MIDTRANS_CLIENT_KEY','MIDTRANS_IS_PRODUCTION' }
    foreach ($k in $clear) { Remove-Item "Env:$k" -ErrorAction SilentlyContinue }
    if ($env:MIDTRANS_IS_PRODUCTION -and $env:MIDTRANS_IS_PRODUCTION -ne 'false') { Stop-Refused 'MIDTRANS_IS_PRODUCTION must be false' }

    # Schema and reference data (categories, learning content, plans). Both are idempotent.
    & (Join-Path $Bin 'tt-seed.exe') migrate -expect-db $Db -expect-port $PgPort -confirm-existing-data $Db
    if ($LASTEXITCODE) { Stop-Refused 'migrations failed' }
    & (Join-Path $Bin 'tt-seed.exe') reference -expect-db $Db -expect-port $PgPort
    if ($LASTEXITCODE) { Stop-Refused 'reference data failed' }

    if (-not (Test-Path $Secret)) {
        $bytes = New-Object byte[] 48
        [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
        [IO.File]::WriteAllText($Secret, [Convert]::ToBase64String($bytes))
    }
    $env:JWT_SECRET = [IO.File]::ReadAllText($Secret).Trim()

    # ---- Video Call (LiveKit, TT-048) -------------------------------------------------------------------
    $video = 'off (-NoVideo or .tools\livekit\livekit-server.exe missing): video calls answer 503'
    foreach ($k in 'LIVEKIT_URL','LIVEKIT_API_URL','LIVEKIT_API_KEY','LIVEKIT_API_SECRET') { Remove-Item "Env:$k" -ErrorAction SilentlyContinue }
    if ($Video) {
        $lkConf = Join-Path $Home_ 'livekit.yaml'
        $lkSecretFile = Join-Path $Home_ 'livekit.secret'
        if (-not (Test-Path $lkSecretFile)) {
            $bytes = New-Object byte[] 36
            [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
            [IO.File]::WriteAllText($lkSecretFile, ([Convert]::ToBase64String($bytes) -replace '[+/=]', 'x'))
        }
        $lkSecret = [IO.File]::ReadAllText($lkSecretFile).Trim()
        # Rebuilt every start (the LAN IP can change). Room auto-create is OFF: only the backend creates rooms.
        @(
            "port: $LkPort", 'bind_addresses: ["0.0.0.0"]',
            'rtc:', "  tcp_port: $LkTcp", "  port_range_start: $LkUdpFrom", "  port_range_end: $LkUdpTo",
            '  use_external_ip: false', "  node_ip: $Ip",
            'room:', '  auto_create: false', '  empty_timeout: 120', '  max_participants: 2',
            'keys:', "  ttdev: $lkSecret", 'logging:', '  level: warn'
        ) | Set-Content -Encoding ascii $lkConf
        $lkLog = Join-Path $Home_ 'livekit.log'
        $lk = Start-Process -FilePath $LkExe -ArgumentList @('--config', $lkConf) -RedirectStandardOutput $lkLog -RedirectStandardError "$lkLog.err" -PassThru -WindowStyle Hidden
        $env:LIVEKIT_URL = "ws://${Ip}:$LkPort"; $env:LIVEKIT_API_URL = "http://127.0.0.1:$LkPort"
        $env:LIVEKIT_API_KEY = 'ttdev'; $env:LIVEKIT_API_SECRET = $lkSecret
        Remove-Variable lkSecret
        $video = "on (LiveKit ws://${Ip}:$LkPort, rooms only via the backend)"
    }

    $mongo = if (Get-NetTCPConnection -State Listen -LocalPort 27017 -ErrorAction SilentlyContinue) { "on ($MongoDb)" } else { 'NOT running: learning progress is not saved (503)' }
    Write-Host ''
    Write-Host '== TemanTumbuh app server ==' -ForegroundColor Green
    '{0,-12} {1}' -f 'database', "$Db on 127.0.0.1:$PgPort (separate, clean cluster)"
    '{0,-12} {1}' -f 'mongodb', $mongo
    '{0,-12} {1}' -f 'email', $email
    '{0,-12} {1}' -f 'payments', $payments
    '{0,-12} {1}' -f 'video call', $video
    Write-Host ''
    Write-Host "  On the phone: long-press the TemanTumbuh logo on the first screen and enter:" -ForegroundColor Cyan
    Write-Host "      ${Ip}:$ApiPort" -ForegroundColor Cyan
    Write-Host '  Phone and laptop must be on the same Wi-Fi (or connect the laptop to the phone hotspot).'
    if ($netCat -eq 'Public') {
        Write-Host "  NOTE: Windows treats this network as Public and blocks incoming connections." -ForegroundColor Yellow
        Write-Host "  Use a trusted network (home Wi-Fi / phone hotspot) and set it to Private in Settings > Network." -ForegroundColor Yellow
    }
    if (-not $fw) {
        Write-Host '  NOTE: allow the port once, in an ADMINISTRATOR PowerShell:' -ForegroundColor Yellow
        Write-Host "      New-NetFirewallRule -DisplayName 'TemanTumbuh app server' -Direction Inbound -Protocol TCP -LocalPort $ApiPort -Action Allow -Profile Private" -ForegroundColor Yellow
    }
    Write-Host ''
    Write-Host "Server running at http://${Ip}:$ApiPort (Ctrl+C stops it and the database)" -ForegroundColor Green
    & (Join-Path $Bin 'tt-api.exe')
} finally {
    # Stop PostgreSQL cleanly first (killing devstack alone would leave postgres.exe running on the port).
    $pgCtl = Join-Path $PgData 'pgruntime/bin/pg_ctl.exe'
    if (Test-Path $pgCtl) { & $pgCtl stop -D (Join-Path $PgData 'pgdata') -m fast -w 2>$null | Out-Null }
    if (-not $stack.HasExited) { Stop-Process -Id $stack.Id -ErrorAction SilentlyContinue }
    if ($lk -and -not $lk.HasExited) { Stop-Process -Id $lk.Id -ErrorAction SilentlyContinue }
    Write-Host 'App server and database stopped.' -ForegroundColor Yellow
    foreach ($k in 'SMTP_PASSWORD','JWT_SECRET','MIDTRANS_SERVER_KEY','LIVEKIT_API_SECRET') { Remove-Item "Env:$k" -ErrorAction SilentlyContinue }
}
