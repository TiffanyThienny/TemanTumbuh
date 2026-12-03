# TemanTumbuh: create (or, explicitly, reset) a development Admin with `seed admin` (ADR 0015).
# The password is typed hidden twice and reaches the seed only through SEED_PASSWORD; it is never written
# to a command line, a file or the console. Process-wide state (environment variables, working directory)
# is saved first and restored in finally.
#
#   powershell -File docs\setup\scripts\seed-admin.ps1 -Database temantumbuh_dev_utf8 -Port 5432 -Email admin@temantumbuh.local
#   ... -AdminId <id> -ConfirmReset      # reset an existing Admin (id printed by a refused create)
#
# Never point it at a database you were not explicitly asked to change.
#
# Exit code: the seed's own code (0 ok, 2 usage, 3 refused, 1 error). If the preflight
# (`seed migrate -plan`, read-only) refuses or fails, the script stops with that code and nothing
# else runs; any other failure before the seed runs exits 1.
param(
    [Parameter(Mandatory)][string]$Database,
    [Parameter(Mandatory)][int]$Port,
    [Parameter(Mandatory)][string]$Email,
    [string]$AdminId = '',
    [switch]$ConfirmReset,
    [string]$BackendDir = '',
    [string]$DbHost = '127.0.0.1'
)
$script:scriptExit = 1
# Default BackendDir is resolved here, not in param(): Windows PowerShell 5.1 can leave $PSScriptRoot empty
# while parameter defaults are bound. The script's own file path is used, so the current directory never matters.
if ($BackendDir -eq '') {
    $scriptDir = $PSScriptRoot
    if (-not $scriptDir -and $MyInvocation.MyCommand.Path) { $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
    if (-not $scriptDir) { "ERROR: cannot determine the script location; pass -BackendDir. Nothing was run."; exit 1 }
    $BackendDir = [IO.Path]::GetFullPath((Join-Path $scriptDir '..\..\..\backend'))
}
& {
    $ErrorActionPreference = 'Stop'
    $dbUrl = "postgres://postgres:postgres@${DbHost}:$Port/${Database}?sslmode=disable"
    $seedExe = Join-Path ([IO.Path]::GetTempPath()) ('tt-seed-' + [guid]::NewGuid().ToString('N') + '.exe')

    $envNames = 'SEED_PASSWORD', 'DATABASE_URL', 'APP_ENV', 'GOPROXY'
    $savedEnv = @{}
    foreach ($n in $envNames) { $savedEnv[$n] = [Environment]::GetEnvironmentVariable($n, 'Process') }
    $startLocation = Get-Location

    $sec1 = $null; $sec2 = $null
    $bstr1 = [IntPtr]::Zero; $bstr2 = [IntPtr]::Zero
    $plain1 = $null; $plain2 = $null
    $seedExit = $null

    try {
        if (($AdminId -ne '') -xor $ConfirmReset) { throw 'A reset needs both -AdminId and -ConfirmReset. Nothing was run.' }
        $goCmd = Get-Command go -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $goCmd) { throw 'go was not found on PATH. Nothing was run.' }
        Set-Location -LiteralPath $BackendDir

        # Build the seed binary offline, so the exit code is the seed's own.
        $env:GOPROXY = 'off'
        & $goCmd.Source build -o $seedExe ./cmd/seed
        if ($LASTEXITCODE -ne 0) { throw "go build failed (exit $LASTEXITCODE). Nothing was run." }

        $env:APP_ENV = 'development'
        $env:DATABASE_URL = $dbUrl
        # Read-only preflight by the seed itself (prints the target state, applies nothing).
        # It exits 3 when it would refuse, 2 for a missing input, 1 for an error.
        & $seedExe migrate -plan -expect-db $Database -expect-port $Port
        $preflightExit = $LASTEXITCODE
        if ($preflightExit -ne 0) {
            $script:scriptExit = $preflightExit
            throw "preflight refused or failed (exit $preflightExit). Nothing was run."
        }

        $sec1 = Read-Host 'Password admin' -AsSecureString
        $sec2 = Read-Host 'Ulangi password admin' -AsSecureString
        $bstr1 = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec1)
        $bstr2 = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec2)
        $plain1 = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr1)
        $plain2 = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr2)
        if ($plain1 -cne $plain2) { throw 'Passwords do not match. Nothing was run.' }

        $env:SEED_PASSWORD = $plain1
        $plain1 = $null; $plain2 = $null
        $seedArgs = @('admin', '-expect-db', $Database, '-expect-port', "$Port", '-email', $Email)
        if ($ConfirmReset) { $seedArgs += @('-admin-id', $AdminId, '-confirm-reset-admin', $Email) }
        & $seedExe @seedArgs
        $seedExit = $LASTEXITCODE
        $script:scriptExit = $seedExit
    }
    catch {
        "ERROR: $($_.Exception.Message)"
    }
    finally {
        if ($bstr1 -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr1) }
        if ($bstr2 -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr2) }
        if ($sec1) { $sec1.Dispose() }
        if ($sec2) { $sec2.Dispose() }
        $plain1 = $null; $plain2 = $null
        foreach ($n in $envNames) {
            if ($null -eq $savedEnv[$n]) { Remove-Item -LiteralPath "Env:$n" -ErrorAction SilentlyContinue }
            else { Set-Item -LiteralPath "Env:$n" -Value $savedEnv[$n] }
        }
        Set-Location -LiteralPath $startLocation.Path
        if (Test-Path -LiteralPath $seedExe) { Remove-Item -LiteralPath $seedExe -Force -ErrorAction SilentlyContinue }
        [GC]::Collect()
        "seed admin exit code: $(if ($null -eq $seedExit) { 'n/a (not run)' } else { $seedExit }); script exit code: $($script:scriptExit)  (0 ok, 2 usage, 3 refused, 1 error)"
    }
}
exit $script:scriptExit
