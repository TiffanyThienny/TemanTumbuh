# Local development: databases, migrations and seeds

Safety rules behind every command below: [ADR 0015](../adr/0015-migration-and-seed-safety-gate.md). All commands are PowerShell, run from `backend/` unless noted.

## Databases on the local devstack cluster (port 5432)
| Database | Role | Who writes to it |
|---|---|---|
| `temantumbuh_dev_utf8` | Development database for new setups (UTF8). Created by devstack. | You, with the commands below |
| `temantumbuh_utf8` | Protected local main database of this machine | Only with an explicit, separate approval |
| `temantumbuh_demo` | Demo data (TT-025). Used only by the demo API (section "Demo environment") | Only `seed create-demo-db`, `seed migrate`/`reference`/`admin` aimed at it, `seed demo` and `seed demo-data`, each only with approval |
| `temantumbuh` | Old database created by the embedded server when the cluster was first initialised (cluster default encoding, WIN1252 on Windows) | Nobody; leave it as it is |

PostgreSQL on port **5433** is not part of TemanTumbuh; never point a command at it.

## New developer flow
```powershell
# 1. Infrastructure without Docker (embedded PostgreSQL 16 + in-process Redis, no MongoDB)
go run ./cmd/devstack -data ..\.tools\devdata-<yourname>
#    It refuses to start on a non-empty data folder whose PG_VERSION is not exactly "16" or "16\n" (nothing is deleted),
#    verifies the cluster identity, creates temantumbuh_dev_utf8 (UTF8) if missing and prints its DATABASE_URL.
#    The library always deletes and re-extracts <data>\pgruntime on start: use a folder only for devstack.
#    -ensure-dev-db=false skips the creation; then no DATABASE_URL is printed unless the database already exists.

# 2. Environment for this shell (development only)
$env:APP_ENV = "development"
$env:DATABASE_URL = "postgres://postgres:postgres@localhost:5432/temantumbuh_dev_utf8?sslmode=disable"

# 3. Inspect, then migrate (only `seed migrate` changes the schema)
#    -plan is read-only, needs the same inputs, and exits 3 when the gate would refuse (0 otherwise).
go run ./cmd/seed migrate -plan -expect-db temantumbuh_dev_utf8 -expect-port 5432
go run ./cmd/seed migrate -expect-db temantumbuh_dev_utf8 -expect-port 5432
#    A database that already holds data also needs: -confirm-existing-data temantumbuh_dev_utf8
#    (take a pg_dump backup first; see "Backups" below).

# 4. Reference data and the first Admin (password only via SEED_PASSWORD; never on the command line)
go run ./cmd/seed reference -expect-db temantumbuh_dev_utf8 -expect-port 5432
powershell -File ..\docs\setup\scripts\seed-admin.ps1 -Database temantumbuh_dev_utf8 -Port 5432 -Email admin@temantumbuh.local

# 5. API (never migrates; refuses a database that is not fully migrated or not UTF8)
$env:JWT_SECRET = "<at least 32 random characters>"
go run ./cmd/api
```

## Seed command reference
| Command | Requirements |
|---|---|
| `seed migrate -expect-db N -expect-port P [-confirm-existing-data N] [-plan]` | `APP_ENV` development/test; local UTF8 server; state NEW or MANAGED_PENDING |
| `seed reference -expect-db N -expect-port P` | schema MANAGED + UTF8; idempotent |
| `seed admin -expect-db N -expect-port P -email E` | creates a **new** Admin only; an existing email is refused |
| `seed admin … -email E -admin-id ID -confirm-reset-admin E` | resets that one Admin: password, ACTIVE, its existing sessions ended (old access tokens invalid through `token_version`, all its refresh tokens revoked in the same transaction). A login or refresh of that Admin running at the same moment is serialised with the reset on the user row: no session based on the old password survives a successful reset (ADR 0015) |
| `seed demo -expect-db temantumbuh_demo -expect-port P [-confirm-existing-data temantumbuh_demo]` | `APP_ENV=development`; only `temantumbuh_demo`; an ACTIVE Admin; reserved demo emails unused |

`APP_ENV=production` is always refused. Passwords: `SEED_PASSWORD` only (the `-password` flag is refused). Exit codes: 0 ok, 1 error, 2 usage/missing input, 3 refused (nothing changed; also `migrate -plan` when it would refuse). `seed-admin.ps1` exits with the seed's code, or with the preflight's code when the preflight refuses.

## Demo environment (TT-025)
The demo environment is fully separate from the primary local setup. Each run below (creating the database, migrating it, seeding it, starting the demo API) needs its own explicit approval.

| | Primary API | Demo API |
|---|---|---|
| Port | `0.0.0.0:8080` | `127.0.0.1:8081` (never 8080) |
| PostgreSQL | `temantumbuh_utf8` | `temantumbuh_demo` |
| MongoDB database | `temantumbuh` | `temantumbuh_demo` |
| Redis | `redis://127.0.0.1:6379/0` | `redis://127.0.0.1:6379/1` (cache keys `tt:v1:…` are not namespaced per database, so the index separates them) |
| Storage | `.tools\devstorage-local` | `.tools\devstorage-demo` |
| Midtrans, FCM | as configured (empty locally) | FCM always unset; Midtrans unset, or **Sandbox only** with `-MidtransSandbox` (TT-029) |
| Background workers | on | off by default (`-Workers` to enable), so the demo data stays stable for QA |
| Accounts | real local accounts | `parent.rina`, `parent.budi`, `parent.sari`, `parent.dodi`, `guru.ani`, `guru.bayu`, `guru.citra`, `guru.dimas` `@demo.temantumbuh.local`, plus the demo Admin |

**Why a script.** The API's own defaults are `MONGO_DB=temantumbuh`, `STORAGE_DIR=./storage` and no Redis URL (`internal/config/config.go`). A demo API started by hand with one variable missing would therefore use the primary MongoDB. The primary configuration stays as it is. Instead, the demo API is started only through `docs\setup\scripts\demo-api.ps1`. In its own process the script:
- sets every placement variable explicitly;
- removes the Midtrans, FCM, `SEED_PASSWORD` and `BFF_SHARED_SECRET` variables;
- reads the values back and compares them with the fixed demo targets;
- refuses (exit 3) on port 8080, Redis index 0, a storage folder that is not exactly `.tools\devstorage-demo` or that is a junction or symlink, or a port that is already in use;
- generates a fresh random `JWT_SECRET`.

**Always start it with `powershell -File`.** `powershell -File .\docs\setup\scripts\demo-api.ps1` runs it in a new PowerShell process, so your shell's environment and working directory are not changed. Never call it directly as `.\docs\setup\scripts\demo-api.ps1`: that runs it inside your current shell, which then keeps the demo variables (`DATABASE_URL`, `MONGO_DB`, `REDIS_URL`, `STORAGE_DIR`, …) and the `backend` working directory, and a later command in that shell could hit the demo targets or lose its primary settings.

### Steps
Each step is a separate block. Run one step, read its result, and continue only when it matches "Expected". **Stop** on any other result, any exit code other than 0, or any output you do not understand: nothing continues automatically, and a refusal (exit 3) has changed nothing. Exit codes of every `seed` command: 0 ok, 1 error (rolled back), 2 usage or missing input, 3 refused. Each step needs its own approval.

`<repo>` is the repository root (here `C:\1.PROJECT\MobileApp`). Use one dedicated PowerShell window for the demo seeding (steps 1–6). Do not run any of these commands in the shell of the primary API.

**Passwords.** The human types them; nobody else knows or writes them.
- They are read hidden (`Read-Host -AsSecureString`, or `seed-admin.ps1`'s own prompt) and are never written into a command line, a file, this document or a chat. No snippet here prints a password, a token or another secret.
- The seed reads the demo password only from the environment variable `SEED_PASSWORD`. To set it, the snippet in step 5 converts the hidden input **temporarily into plaintext**, a normal string, and stores it in `SEED_PASSWORD` of this PowerShell process.
- That value stays available to this process and to every program it starts, such as `go run`, until it is removed. Other processes of the same Windows user can also read it while it is set.
- `ZeroFreeBSTR` only wipes the unmanaged copy used for the conversion. It does **not** remove the plaintext from the process environment or from the .NET string copies in memory, so do not rely on it for that.
- Keep `SEED_PASSWORD` only as long as needed (steps 5 and 6). The cleanup line at the end of step 6 removes it and the temporary variables. Then close the seeding window, which ends the process and its memory.
- The step 8 login check builds a request body that holds the password in plaintext. The snippet removes it right after use. Close that window when the checks are done.

#### Step 1: prepare the environment
Working directory: `<repo>\backend`.

Preconditions:
- devstack is running on 127.0.0.1:5432 (`go run ./cmd/devstack -data ..\.tools\devdata-local`);
- the MongoDB service is running on 127.0.0.1:27017.

The primary API may keep running on 8080.
```powershell
Set-Location <repo>\backend
$env:APP_ENV = "development"
$env:DATABASE_URL = "postgres://postgres:postgres@127.0.0.1:5432/temantumbuh_demo?sslmode=disable"
Remove-Item Env:STORAGE_DIR, Env:MONGO_URI, Env:MONGO_DB, Env:SEED_PASSWORD -ErrorAction SilentlyContinue
"APP_ENV=$env:APP_ENV"; "DATABASE_URL=$env:DATABASE_URL"; "STORAGE_DIR=[$env:STORAGE_DIR] MONGO_DB=[$env:MONGO_DB]"
```
- **Expected:** `APP_ENV=development`; `DATABASE_URL` ends in `/temantumbuh_demo?sslmode=disable`; `STORAGE_DIR` and `MONGO_DB` are empty.
- **Stop if:** `DATABASE_URL` names any other database, or this window is the one running the primary API.
- **Before step 2:** the main session records the row count of every table in `temantumbuh_utf8` with a read-only query (the "before" snapshot).

#### Step 2: create the demo database
Working directory: `<repo>\backend`, same window.
```powershell
go run ./cmd/seed create-demo-db -expect-db temantumbuh_demo -expect-port 5432
$LASTEXITCODE
```
The command only ever creates `temantumbuh_demo`, through the maintenance database `postgres`. There are two successful outputs, and they lead to different paths:
- **`created temantumbuh_demo (UTF8); next: seed migrate, reference, admin, demo-data`, `ok`, `0`:** a **new** database. Continue with step 3.
- **`temantumbuh_demo already exists (UTF8); nothing changed`, `ok`, `0`:** an **existing** database, of unknown history. It may be empty, already migrated, partly migrated, or already hold demo data. Do not assume it is new. In step 3, run only the read-only plan and classify the database with the table there before anything else.
- **Stop if:** the exit code is not 0, for example 3 when it exists with another encoding (nothing is changed).

#### Step 3: migrate the demo database
Working directory: `<repo>\backend`, same window. First the read-only plan:
```powershell
go run ./cmd/seed migrate -plan -expect-db temantumbuh_demo -expect-port 5432
$LASTEXITCODE
```
The plan prints a `preflight:` summary in this form:
```
database=temantumbuh_demo port=5432 address=… server=… encoding=UTF8
state=<STATE> applied=[…] pending=[…]
existing data=<DATA> …
```
Read it first.
- **Stop if:** `database=` is not `temantumbuh_demo`, `port=` is not `5432`, or `encoding=` is not `UTF8`.

Then classify by `state=` and `existing data=`. The migrations currently embedded are only `0001_init`. Note that `0001_init` itself inserts `platform_settings` rows, so every database that has it reports `existing data=HAS_DATA`.

| Preflight summary | Meaning | Plan output, exit code | What to do |
|---|---|---|---|
| `state=NEW`, `existing data=EMPTY`, **and** step 2 printed `created …` | New database, no migration yet | `plan: would apply [0001_init]`, `plan only: nothing applied`, `0` | Continue with "Apply" below. This is the only row that continues |
| `state=NEW`, `existing data=EMPTY`, but step 2 printed `already exists` | An existing database that looks empty, but of unknown history | as above | **Stop.** Report it. The human decides after a read-only inspection; do not apply on your own |
| `state=MANAGED`, `applied=[0001_init]`, `pending=[]` | Existing database, already fully migrated | `reminder: this database holds data; …`, `plan: up to date, nothing to apply`, `0` | **Stop.** Do not apply and do not continue to step 4. It may already hold reference data, an Admin or demo data from an earlier run. Report it. The human decides, after a read-only inspection of its contents, whether to use it as is or to recreate all three demo stores; recreating needs its own approval (see the note after step 6) |
| `state=MANAGED_PENDING` (some applied, some pending) | Existing database, migration incomplete. With only `0001_init` embedded this cannot occur today; it becomes possible once a second migration exists | With `HAS_DATA`: `plan: would refuse: database temantumbuh_demo already holds application data …`, `3`. With `EMPTY`: `plan: would apply […]`, `0` | **Stop in both cases**, even when the plan exits 0. Do not add `-confirm-existing-data` on your own: that needs a `pg_dump` backup and a separate approval |
| `state=MISMATCH` or `state=FOREIGN` | Existing database that does not match these migrations (unknown versions, gaps, or tables without a migration ledger) | `plan: would refuse: schema state …`, `3` | **Stop.** Report the `reason=` text. Nothing can be applied |
| `existing data=UNKNOWN` | The data check could not complete | `plan: would refuse: existing-data check did not complete …`, `3` | **Stop** and report |
| Anything else, or exit 1/2 | Unexpected | — | **Stop** and report |

If the state cannot be determined from the output, stop. Run only read-only checks (`migrate -plan` again) and ask before continuing.

**Apply** (only for `state=NEW`, `existing data=EMPTY` **after `created …` in step 2**):
```powershell
go run ./cmd/seed migrate -expect-db temantumbuh_demo -expect-port 5432
$LASTEXITCODE
```
- **Expected:** the same preflight summary, then `applied [0001_init]` and `0`.
- **Stop if:** the exit code is not 0. For example, the database changed between the plan and the migration lock: the command refuses, and nothing is applied.
- If it prints `migrations up to date (another process applied them …)`, another process is using this database: **stop** and report.

Then the reference data (categories, learning content, the "Bulanan" plan). The command is idempotent and requires `state=MANAGED`:
```powershell
go run ./cmd/seed reference -expect-db temantumbuh_demo -expect-port 5432
$LASTEXITCODE
```
- **Expected:** `ok` and `0`.

#### Step 4: create the demo Admin
Working directory: `<repo>\backend`, same window. Parameters of `seed-admin.ps1`:
- `-Database` and `-Port` (mandatory);
- `-Email` (mandatory);
- optional `-DbHost` (default `127.0.0.1`).

The script has no name parameter; the Admin is named "Admin TemanTumbuh". The script builds its own `DATABASE_URL` from these, runs the read-only `migrate -plan` preflight, asks for the password twice (hidden), and restores the environment afterwards.

Use **`admin@temantumbuh.local`**, an email **outside** the demo domain. `seed demo-data` verifies that every account on `@demo.temantumbuh.local` has a name ending in "(Demo)" (`internal/seed/demodata.go`); an Admin on that domain named "Admin TemanTumbuh" would make that check fail and roll the whole demo-data run back.
```powershell
powershell -File ..\docs\setup\scripts\seed-admin.ps1 -Database temantumbuh_demo -Port 5432 -Email admin@temantumbuh.local
$LASTEXITCODE
```
- **Expected:**
  - the script's read-only preflight, now on the migrated database: `state=MANAGED`, `existing data=HAS_DATA`, the `reminder: …` line, `plan: up to date, nothing to apply`;
  - two hidden password prompts;
  - `admin ready: <id>`, `ok`;
  - the line `seed admin exit code: 0; script exit code: 0 …`, and `0`.
- **Stop if:** any other exit code. An existing email is refused (exit 3) and nothing changes; this script never resets an account unless `-AdminId` and `-ConfirmReset` are given (do not use them here).

#### Step 5: seed the demo data (first run)
Working directory: `<repo>\backend`, same window. Do not start the demo API, run another seed command or change Admins between step 5 and step 6.

The password typed here becomes the password of all 8 demo accounts. It must pass the normal password rules, otherwise the command exits 2 and nothing is written.

As explained under "Passwords" above, the snippet puts the password **in plaintext** into `SEED_PASSWORD` of this window's process. It stays there through step 6 and is removed by step 6's cleanup line. `ZeroFreeBSTR` below wipes only the temporary unmanaged copy.
```powershell
$env:MONGO_URI = "mongodb://127.0.0.1:27017"
$env:MONGO_DB = "temantumbuh_demo"
$sec = Read-Host -AsSecureString "Demo account password"
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
$env:SEED_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr); $sec.Dispose(); Remove-Variable sec, bstr
go run ./cmd/seed demo-data -expect-db temantumbuh_demo -expect-port 5432 -storage-dir ..\.tools\devstorage-demo
$LASTEXITCODE
```
- **Expected:** `demo data in temantumbuh_demo (Admin actor <id>, storage <repo>\.tools\devstorage-demo)`, the list of the 8 demo accounts (role, status, email), a line `inserted (all 0 means it was already complete): …` with non-zero counts and `mongo learning_sessions 12, learning_events 88`, then `ok` and `0`.
- **Stop if:**
  - any other exit code; 3 means a gate refused and nothing was written;
  - the storage path printed is not `<repo>\.tools\devstorage-demo`;
  - exit 1 with the message `PostgreSQL demo data committed, MongoDB failed after … ; run demo-data again (it is idempotent)`. This is the one exception to "stop": in the same window, with `SEED_PASSWORD`, `MONGO_URI` and `MONGO_DB` still set, run only the `go run ./cmd/seed demo-data …` line once more (do not run the password lines again). It must end with `ok` and `0`, then continue with step 6. If it fails again, stop and report.
- **Whenever you stop at step 5** (any failure), run step 6's cleanup line before doing anything else: `Remove-Item Env:SEED_PASSWORD, Env:MONGO_URI, Env:MONGO_DB, Env:DATABASE_URL, Env:APP_ENV -ErrorAction SilentlyContinue`. Then close the window, so the plaintext password does not stay in the environment.

#### Step 6: rerun to verify idempotency
Working directory: `<repo>\backend`, same window, directly after step 5. `SEED_PASSWORD`, `MONGO_URI` and `MONGO_DB` are still set.
```powershell
go run ./cmd/seed demo-data -expect-db temantumbuh_demo -expect-port 5432 -storage-dir ..\.tools\devstorage-demo
$LASTEXITCODE
Remove-Item Env:SEED_PASSWORD, Env:MONGO_URI, Env:MONGO_DB, Env:DATABASE_URL, Env:APP_ENV -ErrorAction SilentlyContinue
"SEED_PASSWORD still set: $([bool]$env:SEED_PASSWORD)"
```
- **Expected:** every count in the `inserted …` line is `0`, including `mongo learning_sessions 0, learning_events 0`, then `ok` and `0`, and finally `SEED_PASSWORD still set: False`. The last line prints only True or False, never the value.
- Run the cleanup line even when the rerun fails, so the plaintext password does not stay in the environment.
- **Stop if:** any count is non-zero or the exit code is not 0.
- **After step 6:** the main session repeats the row-count snapshot of `temantumbuh_utf8` and compares it with step 1. Any difference: stop and report.

Close this window afterwards.

Once QA has used the demo data, do not rerun `demo-data`: QA edits make the rerun verification fail (fail-closed). To reset, recreate all three stores together: PostgreSQL `temantumbuh_demo`, MongoDB database `temantumbuh_demo` and the folder `.tools\devstorage-demo`. Deleting or recreating each of them needs a separate, explicit approval. This document gives no delete command on purpose. After a reset, start again at step 1.

#### Step 7: check, then start the demo API
Working directory: `<repo>` (repository root), a **new** PowerShell window. First the check, which starts nothing and connects to nothing:
```powershell
Set-Location <repo>
powershell -File .\docs\setup\scripts\demo-api.ps1 -Check
$LASTEXITCODE
```
- **Expected:** the configuration table with `HTTP_ADDR 127.0.0.1:8081`, `DATABASE_URL …/temantumbuh_demo`, `MONGO_DB temantumbuh_demo`, `REDIS_URL redis://127.0.0.1:6379/1`, `STORAGE_DIR <repo>\.tools\devstorage-demo`, `storage exists True`, the `unset` list, `CHECK ONLY: configuration valid; nothing started, no connection made.`, and `0`.
- **Stop if:** `REFUSED: …` (exit 3), or `storage exists False` (step 5 did not write files).

Then start it in the same window. It keeps running in the foreground; Ctrl+C stops it.
```powershell
powershell -File .\docs\setup\scripts\demo-api.ps1
```
- **Expected:** the yellow banner `Starting the DEMO API on http://127.0.0.1:8081` and the API's startup log.
- **Stop if:** the process exits. The API refuses a database that is not fully migrated or not UTF8.

#### Step 8: verify login and demo data
Working directory: any, a third PowerShell window. Do not use the demo API from clients before all five checks pass.
1. Health:
   ```powershell
   Invoke-RestMethod http://127.0.0.1:8081/api/v1/health/ready
   ```
   - **Expected:** `postgres`, `redis` and `mongo` are `up`, `fcm` is `not_configured`, and `midtrans` is `not_configured` (or `configured` when started with `-MidtransSandbox`).
   - **Stop if:** `mongo` is `down`, or `midtrans` is `configured` although you did not pass `-MidtransSandbox`.
2. PostgreSQL is the demo database. Two checks: the demo login must work on 8081, and the **primary** API on 8080 must actively reject it, because demo accounts exist only in `temantumbuh_demo`. The snippet prints neither the password nor any token. The request body holds the password in plaintext until `Remove-Variable`.
   ```powershell
   $sec = Read-Host -AsSecureString "Demo password"
   $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
   $body = @{ email = "parent.rina@demo.temantumbuh.local"; password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) } | ConvertTo-Json
   [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr); $sec.Dispose()
   try { $r = Invoke-RestMethod -Method Post http://127.0.0.1:8081/api/v1/auth/login -ContentType application/json -Body $body; "8081 login ok: $([bool]$r.data.tokens.access_token)" } catch { "8081 LOGIN FAILED: STOP" }
   try {
       Invoke-RestMethod -Method Post http://127.0.0.1:8080/api/v1/auth/login -ContentType application/json -Body $body | Out-Null
       "8080 isolation: FAIL (the primary API accepted the demo account): STOP"
   } catch {
       $resp = $_.Exception.Response; $details = $_.ErrorDetails
       if ($null -eq $resp) { "8080 isolation: NOT VERIFIED (primary API not reachable: $($_.Exception.Message))" }
       else {
           $status = [int]$resp.StatusCode
           $code = ''; if ($details -and $details.Message) { try { $code = ($details.Message | ConvertFrom-Json).error.code } catch { } }
           if ($status -eq 401 -and $code -eq 'INVALID_CREDENTIALS') { "8080 isolation: PASS (primary API rejected the demo account: 401 INVALID_CREDENTIALS)" }
           else { "8080 isolation: NOT VERIFIED (primary API answered $status $code)" }
       }
   }
   Remove-Variable body, sec, bstr
   ```
   - First line, **expected:** `8081 login ok: True`. **Stop if** it is `8081 LOGIN FAILED` or `False`.
   - Second line: three possible results, and they are **not** equivalent:
     - **`8080 isolation: PASS …`:** the primary API is running and rejected the demo account with `401 INVALID_CREDENTIALS`. This is the expected result.
     - **`8080 isolation: NOT VERIFIED …`:** the primary API was not reachable (connection refused, not running), or it answered with something else, for example `429 RATE_LIMITED` after repeated attempts. Isolation is **not proven** by this check. Record it as NOT VERIFIED; do not count it as a pass. To prove it, start the primary API (with approval) and repeat this check later.
     - **`8080 isolation: FAIL …`:** the primary API accepted a demo account, so the two APIs share a database. **Stop all testing at once.** Stop the demo API (Ctrl+C) and report.

   Only `401 INVALID_CREDENTIALS` counts as a rejection. The API returns it for both an unknown email and a wrong password (`internal/app/users.go`).
3. MongoDB is `temantumbuh_demo`:
   ```powershell
   $s = Invoke-RestMethod http://127.0.0.1:8081/api/v1/learning/sessions -Headers @{ Authorization = "Bearer $($r.data.tokens.access_token)" }
   $s | ConvertTo-Json -Depth 4 | Select-String '"id"' | Measure-Object | Select-Object -ExpandProperty Count
   ```
   - **Expected:** a number greater than 0. Bunda Rina has 8 seeded sessions, and they exist only in MongoDB `temantumbuh_demo`.
   - **Stop if:** `0`, which means the API reads another MongoDB database: stop the demo API (Ctrl+C).
4. Storage is the demo folder: in the app or web, a purchased demo material (Materi Saya) downloads, and the file says "DEMO".
5. Redis cannot be inspected through the API. The step 7 `-Check` output and banner show `REDIS_URL …/1`.

Afterwards: `Remove-Variable r, s`.

**Telling the two APIs apart:**
- the port (8081 vs 8080);
- the yellow "TemanTumbuh DEMO API" banner in the demo window;
- the data itself: names ending in "(Demo)", `[DEMO]` titles, `DEMO-` order codes;
- the clients point at one API at a time, as shown in the next paragraph.

**Clients.**
- *Phone:* run `adb reverse tcp:8080 tcp:8081`, so the app's `127.0.0.1:8080` reaches the demo API. Run `adb reverse tcp:8080 tcp:8080` to switch back. Log in again after switching, because tokens from one API are not valid on the other.
- *Web:* not verified yet. A second Next dev server for the demo would need `API_BASE_URL=http://localhost:8081` and its own port. It is set up with the visual check, after approval.

## Backups
Before applying migrations to any database that holds data (`-confirm-existing-data`), take a dump with the PostgreSQL client tools, for example:
```powershell
& 'C:\Program Files\PostgreSQL\18\bin\pg_dump.exe' -h 127.0.0.1 -p 5432 -U postgres -Fc -f <backup-file>.dump <database>
```
Before running devstack on an existing data folder (e.g. `.tools\devdata-local`), back up the folder: the embedded server reuses a folder whose `PG_VERSION` is exactly `16`/`16\n` even if its other contents are damaged. If devstack refuses because `PG_VERSION` has other content (for example `16\r\n` after a copy that converted line endings), it changed nothing; back up the folder before you inspect that file.

## Old backend binaries
A backend built before TT-019 still migrates at startup without a lock. Replace every running old binary (stop and restart only with approval) before any migration after `0001_init` exists, and never run an old binary against a database migrated by a newer one.

## Known limitations
- The local-server check cannot detect an SSH tunnel; `APP_ENV` is self-declared.
- `SEED_PASSWORD` is visible to other processes of the same OS user while the command runs; clear it afterwards (the script below does).
- `seed demo` runs once per `temantumbuh_demo`. `seed demo-data` is idempotent: it inserts only missing demo rows and never updates or deletes. Its dates are fixed at the first run. To get fresh "upcoming" bookings, recreate all three demo stores together: PostgreSQL `temantumbuh_demo`, MongoDB database `temantumbuh_demo` and `.tools\devstorage-demo`. Recreating only PostgreSQL would leave stale MongoDB documents and orphaned files. Deleting or recreating any of them needs its own approval.
- Docker Compose is **not verified** for migrations and seeds: the local-server check uses the server-side address, which may not be loopback through a published container port, and Compose creates `temantumbuh`, not `temantumbuh_dev_utf8`. Use devstack (ADR 0015).
- The devstack data check has an accepted gap: a `PG_VERSION` changed between the check and the server start is not detected.
- `MANAGED` means the migration ledger is complete; the tables themselves are not verified.
- `Migrate` re-applies the whole gate under its lock and refuses a database that changed since the preflight; it cannot see ordinary application writes made after that check, so take the `pg_dump` first.
- Before migration 0002 exists, every running backend binary built before TT-019 must be replaced (see "Building the API").

## Building the API (without replacing a running one)
```powershell
$env:GOPROXY = "off"                      # use the local module cache only
$out = "..\.tools\build\api-<timestamp>"  # a new folder; never the path of a running binary
go build -trimpath -o "$out\api.exe" ./cmd/api
Get-FileHash -Algorithm SHA256 "$out\api.exe"
go version -m "$out\api.exe"              # Go version and module info (no VCS info: the repo has no Git)
```
The build does not touch any database. Replacing a running API is a separate, approved step: stop the old process, start the new binary with the same environment, and check `GET /api/v1/health/ready`. The new binary refuses to start on a database that is not MANAGED and UTF8, and it never migrates.

## Midtrans Sandbox on the demo API (TT-029)
The Android debug app pays through the backend's real Midtrans flow, also in demo mode. Without keys, checkout answers 503 `PAYMENT_NOT_CONFIGURED`, and the app says payment is not active.

To enable the Sandbox (never production keys):
1. Get the Sandbox keys from https://dashboard.sandbox.midtrans.com (Settings → Access Keys). Do not paste them into chat, files in the repo or tickets.
2. Stop the running demo API with Ctrl+C in its window. A restart signs every demo user out, because a new `JWT_SECRET` is generated; log in again in the app.
3. Start it with the switch:
   ```powershell
   powershell -File .\docs\setup\scripts\demo-api.ps1 -MidtransSandbox
   ```
   - The script asks for the server key with a hidden prompt and then for the client key. Alternatively, set `$env:TT_DEMO_MIDTRANS_SERVER_KEY` and `$env:TT_DEMO_MIDTRANS_CLIENT_KEY` in your own shell first; for the server key use `Read-Host -AsSecureString` rather than typing it on a command line that lands in history.
   - The script refuses keys that do not start with `SB-Mid-server-` / `SB-Mid-client-`, forces `MIDTRANS_IS_PRODUCTION=false` and never prints the keys.
4. Check: `Invoke-RestMethod http://127.0.0.1:8081/api/v1/health/ready` shows `midtrans: configured`.

There is no notification URL, because no public port or tunnel is used. The status is confirmed by the backend's Get Status re-check:
- every time the app returns from the Snap page;
- when the parent taps "Periksa Status" (`POST /orders/{id}/refresh-status`);
- with `-Workers`, by the reconciliation worker.

Paying in Snap: use the Midtrans Sandbox simulator or the Sandbox test cards from the Midtrans docs.
