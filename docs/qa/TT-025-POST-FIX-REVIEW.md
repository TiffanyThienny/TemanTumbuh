# TT-025 Demo database seed: post-fix safety re-review (M-01 to M-04)

- **Date:** 2026-11-25
- **Reviewer:** `tt-reviewer` (independent; read-only)
- **Task:** `.collaboration/tasks/TT-025-demo-database-seed.md`
- **First audit:** `docs/qa/TT-025-DEMO-DATABASE-IMPLEMENTATION-REVIEW.md` (M-01 to M-04, L-01 to L-11)
- **Report path:** chosen by the human (approved exception to `docs/qa/` ownership).

> **Nothing other than this report was created or changed in the repository.** No implementation, test, documentation or config file was edited. No database was created, migrated or seeded. No `go run ./cmd/seed ...` was run. The demo API was not started; `demo-api.ps1` ran only with `-Check`. Nothing connected to PostgreSQL :5432, MongoDB :27017 or Redis :6379. The contents of `.tools/devstorage-local` and `.tools/devstorage-demo` were not read or written. No running process was stopped. Two throw-away probes were created only in the session scratchpad, outside the repository: a name-folding probe and a storage-gate probe on a fake repository with a junction (§1.3). The junction was removed afterwards with `rmdir`, which does not touch the link target.

Source legend:
- **[V]**: verified by this reviewer, by reading the code or running a command.
- **[R-B]**: reported by `tt-backend`, not re-verified here.
- **[R-M]**: reported by the main session, not re-verified here.

---

## 1. M-01 storage isolation: FIXED for every accidental case, with one deliberate-bypass residual (Low)

### 1.1 What the code does [V]
`backend/internal/seedcmd/seedcmd.go`:
- **`CheckDemoStorageDir`** (786-841):
  1. It requires `-storage-dir`.
  2. It takes the root from `Options.RepoRoot`, or from `FindRepoRoot(os.Getwd())`.
  3. `isRepoRoot` (722-736) requires `<root>/.tools` to be a folder and `<root>/backend/go.mod` to declare exactly `module github.com/temantumbuh/backend`.
  4. It resolves both `dir` and `<root>/.tools/devstorage-demo` with `resolvePath` (692-719): `Abs` + `Clean`, then `EvalSymlinks` on the deepest existing ancestor, with the missing parts appended.
  5. It requires `samePath` (`strings.EqualFold` on Windows, 670-675).
  6. It runs `checkPlainDirs` (761-776): `Lstat` of `<root>/.tools`, `devstorage-demo`, `devstorage-demo/public` and `devstorage-demo/private`. Each must be absent or `Type() == ModeDir`.
  7. It refuses overlap in both directions with `STORAGE_DIR` (default `./storage`), `<root>/.tools/devstorage-local` and `<root>/.tools/devstorage`.
  8. It returns the resolved `got`.
- **`demoData`** (869) calls the gate before `openChecked` (873) and before `OpenLearning` (878). It opens storage only inside the transaction, through `platform.NewLocalStorage(dir)` (892), using the path the gate returned.

### 1.2 Case-by-case [V]

| Case | Result | Evidence |
|---|---|---|
| Exact path, absolute, relative from `backend\`, trailing separator, `.\`, harmless `..` | accepted | `Abs`/`Clean` are lexical, and the Win32 path rules treat `..` lexically too. Test `valid` (seed_demodata_test.go:697-731), including the "relative" case, which ran: its skip log was not printed |
| `..` escape (`devstorage-demo\..\devstorage-local`), nested in `devstorage-local`, `DEVSTORAGE-LOCAL\x\devstorage-demo`, repo root, other drive or temp, nested `devstorage-demo\devstorage-demo`, `.tools` itself, `devstorage`, `devstorage-local` | refused (exit 3, no rows, Mongo not opened, nothing created) | Tests `invalid` and `command` (733-791) |
| Drive-letter and ASCII case (`.TOOLS\DevStorage-Demo`) | accepted as the same folder | `EqualFold`. When the folder exists, `EvalSymlinks` normalises the case to the name on disk. When it does not exist yet, the typed case is kept, which is the same folder on a case-insensitive volume |
| 8.3 short names (`DEVSTO~1`) | fail-closed | `filepath.Abs` does not expand short names. `EvalSymlinks` normalises existing components to their long names (Go `toNorm`/`FindFirstFile`), so a short name of `devstorage-local` resolves to `devstorage-local` and is refused, and an unknown short name never equals the approved path |
| `\\?\C:\...`, `\\localhost\C$\...`, UNC | fail-closed | Acceptance needs string equality with the resolved approved path, which never has such a prefix |
| Symlink or junction named `devstorage-demo`, `.tools`, `public`, `private` | refused | In Go 1.26 (`go.mod` `go 1.26.0`, toolchain 1.26.10, `winsymlink` default 1), `Lstat` of a junction reports `ModeIrregular` without `ModeDir` (`src/os/types_windows.go:177-228`), so `checkPlainDirs` refuses it. A symlink reports `ModeSymlink`, also refused |
| Link above the repository root (the root itself or its parents) | not checked; acceptable | It moves the whole repository consistently, so it cannot single out the demo folder |
| Deeper subfolders created later | not applicable | `LocalStorage.Put` writes only `public/<32 hex>.<ext>` or `private/<32 hex>.<ext>` (`platform/storage.go:24,43-66`). There are no deeper folders |
| Existing files | never modified | `O_CREATE\|O_EXCL` with random names. Rollback deletes only `res.NewFileKeys` (seedcmd.go:903-907), and `Delete` ignores invalid keys |
| `FindRepoRoot` picks an unexpected root | no | It walks up only from the working directory and needs this module's `go.mod` plus `.tools`. From outside the repository it fails (test `TestDemoDataFindRepoRoot`). `backend\` itself has no `backend\backend\go.mod`, so the walk continues to the real root |

**Link subtests:**
- `link named devstorage-demo into devstorage-local` and `link as the private area` both **ran and passed; neither was skipped** (§4).
- They used **junctions**: Developer Mode is not set and the shell is not elevated, so `os.Symlink` fails and `makeDirLink` falls back to `mklink /J`.
- The symlink branch was therefore not exercised on this machine. By code reading it is also refused (`ModeSymlink` ≠ `ModeDir`).

### 1.3 Residual: the Unicode case-fold comparison accepts a different folder (Low) [V, reproduced]
- `samePath` uses `strings.EqualFold`, which applies full Unicode simple folding. NTFS compares names with its own upcase table, and the two do not agree.
- **Scratch reproduction:** `EqualFold("devstorage-demo", "dev\u017Ftorage-demo")` is `true` (U+017F LATIN SMALL LETTER LONG S), and NTFS let both folders exist side by side.
- **Probe on a fake repository in the scratchpad** (calling the real `seedcmd.CheckDemoStorageDir`): with `<root>\.tools\devſtorage-demo` created as a **junction to `devstorage-local`**, the gate returned `accepted=true got=...\.tools\devſtorage-demo`. The reasons:
  - Go 1.26 `EvalSymlinks` does not follow mount points;
  - `checkPlainDirs` inspects only the ASCII-named `devstorage-demo`, not the folder actually returned;
  - the overlap check (`sameOrInside`, `strings.ToLower`, lexical) sees no overlap.
- **Impact:** new random-named demo files would be written into the main storage. Existing files still cannot be overwritten (`O_EXCL`), and rollback still deletes only new keys.
- **Preconditions:** someone deliberately creates a junction whose name differs from `devstorage-demo` only by a Unicode fold variant, and passes that exact name to `-storage-dir`. It does not happen by accident, and the documented command uses the ASCII path.
- **Related cosmetic issue:** `sameOrInside` uses `ToLower` while `samePath` uses `EqualFold`, so the two comparisons are inconsistent.

### 1.4 TOCTOU [V]
- The gate runs before the DB connection, before the Mongo ping (up to 5 s) and before the transaction.
- `NewLocalStorage` → `MkdirAll` and `Put` do **not** check again.
- A junction planted at `devstorage-demo`, `public` or `private` inside that window would be followed. This needs a concurrent local actor with write access to the repository, who could write to `devstorage-local` directly anyway. Low.

## 2. M-02 notification idempotency: FIXED [V]

- **BOOKING_CONFIRMED** (`backend/internal/seed/demodata.go:1100-1106`): the dedupe key is `booking-confirmed:<booking id>`. The notification id is `DemoID("notification:"+user+":"+dedupe)` (339), so it is date-free.
- **Every other identity was rechecked** (all `notify`/`notifyAdmins` calls and all `DemoID` keys). None contains a time or a value computed from `now`:
  - `teacher-verif-req:`, `teacher-verif:` and `material-pending:<id>:<DemoID>`;
  - `moderation:<DemoID(material,n)>`;
  - `payment-pending:` and `<status>:<order>`;
  - `admin-payment-failed:`, `access:`, `sold:`, `refunded*:`, `refund-req:` and `refund-decision:`;
  - `sub-active:`, `sub-expiring:` and `sub-expired:`;
  - `booking-paid:`, `booking-new:`, `booking-rejected:` and `booking-completed:`;
  - `payout:` and `report:`;
  - row ids `user:`, `material:`, `service:`, `order:`, `booking:`, `payment:`, `item:`, `entitlement:`, `refund:`, `subscription:`, `commission:<order>`, `payout:`, `report:`, `verification:`, `availability:<t>:<i>`, `file:<m>:<kind>`, `moderation:<m>:<n>` and `audit:<action>:<target>`;
  - Mongo `session:<key>` and `event:<key>:<n>`.

  The claim that BOOKING_CONFIRMED was the only run-date-dependent identity holds.
- **Insert-only:**
  - every statement is `INSERT ... ON CONFLICT DO NOTHING`, either without a target or on `(id)`/`(user_id)`;
  - there is no DELETE or TRUNCATE;
  - there are exactly two UPDATEs, on rows the seeder owns:
    - `material_files` when a demo file is missing from storage (651);
    - `materials.sales_count + 1`, only when the entitlement insert affected 1 row (872-876);
  - Mongo uses `$setOnInsert` with upsert by `_id` (`demodata_mongo.go:58`), and nothing is deleted.
- **Date-dependent logic on a rerun.** Every `now`-dependent value feeds only into rows whose deterministic id already exists, so `ON CONFLICT` skips them:
  - `b.at()`;
  - `demoSlot` (997-1018, weekday search);
  - the future/past booking assertions (1033-1038);
  - the subscription `activeStart`/`expiredEnd` (943-949);
  - notification `read_at` (342).

  `ON CONFLICT (id) DO NOTHING` on `consultation_bookings` checks the arbiter first, so a recomputed slot never reaches the exclusion constraint. `VerifyDemoData` checks the stored rows, not recomputed ones.
  - **+9 days:** shifts the weekday by 2, so it exercises a different `demoSlot` search path. It crosses the 48 h `read_at` threshold and moves the "future" bookings closer to or past `now`, but never past the 24 h assertion, which is evaluated on the new slot. The subscription windows are recomputed and their inserts skipped.
  - **No calendar-bucketed logic** (week, month or year boundaries) exists in the seeder: every date is relative.
  - **Conclusion:** +9 days is representative, and any later date behaves the same way, because no branch inserts based on a comparison with stored rows.
- **Regression test `TestDemoDataRerunOnLaterDate`** (seed_demodata_test.go:872-952). It checks:
  - run 2 at `day+9`;
  - every per-table "inserted" count is 0;
  - equal row counts for **every** `public` base table;
  - **a full-row md5 checksum per table** (`tableSum`: `md5(string_agg(x::text ...))`, seedcmd_test.go:211-218);
  - the notification `id user_id dedupe_key` list is identical;
  - exactly 3 BOOKING_CONFIRMED rows, all keyed by booking id;
  - Mongo compared as the JSON of the whole fake store (sessions and events);
  - the storage file count.

  **Limits:**
  - Mongo is the in-memory `fakeLearning`, not real `$setOnInsert` (by code reading it is equivalent).
  - Files are compared by count, not by content. That is sufficient, because existing files are never rewritten.

## 3. M-03 / M-04 demo API isolation: FIXED, with doc caveats [V]

### 3.1 `docs/setup/scripts/demo-api.ps1`

| Item | Value set in the script's own process | Read back and refused on mismatch |
|---|---|---|
| PostgreSQL | `DATABASE_URL=postgres://postgres:postgres@127.0.0.1:<PgPort>/temantumbuh_demo?sslmode=disable` (58) | yes (73-76, 80) |
| MongoDB | `MONGO_URI=mongodb://127.0.0.1:27017`, `MONGO_DB=temantumbuh_demo` (59-60) | yes (81) |
| Redis | `REDIS_URL=redis://127.0.0.1:6379/<1..15>`; 0 is refused (42, 61) | yes (82) |
| Storage | `STORAGE_DIR=<root>\.tools\devstorage-demo`, the root taken from `$PSScriptRoot`. A reparse point on the leaf is refused (44-51) | yes |
| HTTP | `HTTP_ADDR=127.0.0.1:<Port>`; 8080 refused; busy port refused (40, 85-86) | yes |
| Workers | `WORKERS_ENABLED=false` unless `-Workers` | yes |
| Removed | `MIDTRANS_SERVER_KEY`, `MIDTRANS_CLIENT_KEY`, `MIDTRANS_IS_PRODUCTION`, `MIDTRANS_NOTIFICATION_URL`, `MIDTRANS_FINISH_URL`, `FCM_CREDENTIALS_FILE`, `FCM_PROJECT_ID`, `SEED_PASSWORD`, `BFF_SHARED_SECRET` (66-70) | yes (77-79) |
| JWT | a fresh 48-byte random `JWT_SECRET`, set only after `-Check` (102-104) | n/a |

- **Redis index.** go-redis v9.23.0 `ParseURL` sets `o.DB` from the path (`options.go:929-941`) and sends `SELECT` on connect when DB ≠ 0 (`redis.go:1081`). devstack's miniredis v2.40.0 accepts any `SELECT n ≥ 0` (`cmd_connection.go:216-237`). No code path uses `FLUSHALL`, `FLUSHDB`, `SWAPDB` or `SELECT` (grep). If Redis is down, the API runs without cache (`cmd/api/main.go:54-62`), which is safe.
- **What the API reads.** Every variable comes from `internal/config/config.go:77-99`. There is no other runtime `os.Getenv` (grep: only `cmd/seed/main.go` passes `os.Getenv` to seedcmd). The variables:
  - `APP_ENV`, `HTTP_ADDR`, `DATABASE_URL`, `MONGO_URI`, `MONGO_DB`, `REDIS_URL` and `JWT_SECRET`;
  - `ACCESS_TOKEN_TTL_MINUTES` and `REFRESH_TOKEN_TTL_DAYS`;
  - `STORAGE_DIR` and `PUBLIC_BASE_URL`;
  - the five `MIDTRANS_*` and `PAYMENT_EXPIRY_MINUTES`;
  - `FCM_CREDENTIALS_FILE` and `FCM_PROJECT_ID`;
  - `BFF_SHARED_SECRET`, `WORKERS_ENABLED` and `CORS_ORIGINS`.

  No email provider variable exists.
- **Not set by the script, so inherited** (none of them affects data placement):
  - `ACCESS_TOKEN_TTL_MINUTES`, `REFRESH_TOKEN_TTL_DAYS`: token lifetime only.
  - `PAYMENT_EXPIRY_MINUTES`: an invalid value makes `config.Load` refuse to start (fail-closed), and checkout is 503 anyway.
  - `CORS_ORIGINS`: browser origins only; the BFF calls server-side.
  - pgx `PG*` variables: the URL's host, port, database and sslmode take precedence. `PGOPTIONS`, `PGSERVICE` and the like could still alter session settings (edge case, Low).
  - Go toolchain variables for `go run` (`GOFLAGS`, `GOWORK`, `GOTOOLCHAIN`): an edge case; they could change what gets built (Low).
- **Primary configuration unchanged [V]:** `config.go` defaults are still `MONGO_DB=temantumbuh`, `STORAGE_DIR=./storage` and `HTTP_ADDR=:8080`. `cmd/api/main.go` is unchanged in behaviour. The script edits no file.
- **`-Check` exits before anything starts or connects [V, by reading 27-99 before running it].** Before `exit 0` (line 98), it only:
  - runs `Resolve-Path`, `Test-Path` and `GetFullPath`;
  - runs `Get-Item` on the storage folder itself (metadata only; the folder does not exist yet: `storage exists False`);
  - changes its own process environment;
  - runs `Get-NetTCPConnection`, a local OS query that is not a network connection;
  - prints, with `DATABASE_URL` masked.

  JWT generation, `Set-Location` and `go run ./cmd/api` come after the exit.
- **`go run ./cmd/api` gets the script's own process environment:** it is a child of the `powershell -File` process, launched after `Set-Location $Backend`.
- **Port busy:** refused before start. If `Get-NetTCPConnection` were missing, `$ErrorActionPreference='Stop'` turns that into a terminating error, which is fail-closed. A race after the check makes `ListenAndServe` fail after the DB check and the `MkdirAll` of the demo storage, which is harmless.
- **Another working directory:** works. It ran from `C:\Users\Thienny`; paths are derived from `$PSScriptRoot`.
- **Execution policy:** `RemoteSigned` for CurrentUser and LocalMachine [V], so a local script runs. Under `Restricted` the script would not run at all (fail-closed).
- **Caveat (Low, doc):** the statement "Your shell's environment is not changed" (local-development.md:76) holds only for `powershell -File`. If the script is invoked as `.\docs\setup\scripts\demo-api.ps1` or `& ...` inside an existing session, even with `-Check`:
  - lines 69-70 set `DATABASE_URL`/`MONGO_DB`/`STORAGE_DIR`/`REDIS_URL`/`HTTP_ADDR` to the demo values in the caller's session;
  - they delete the caller's `MIDTRANS_*`/`FCM_*`/`BFF_SHARED_SECRET`;
  - `Set-Location` moves the caller into `backend\`.

  A primary API or seed command started later in that window would then target the demo stores. The direction is demo-ward, not toward the primary stores, but it is still a surprise. Fix: the script could refuse unless it runs in its own process, or the doc could say "only with `powershell -File`".
- **Minor:**
  - Line 45 compares an expression with itself (a tautology).
  - The script's reparse check covers only the leaf, not `.tools`, `public` or `private`. The seeder checks all four at seed time, but nothing re-checks them at API start.
  - `PUBLIC_BASE_URL=http://localhost:8081` while the API binds `127.0.0.1`. Browsers that try `::1` first fall back; Android does not render `cover_url` (no image loader in `android/app/src/main`).

### 3.2 `docs/setup/local-development.md` "Demo environment" (55-131) against the code [V]
- **Databases table** (5-11) and **primary vs demo table** (60-68): consistent with the script and with `config.go`.
- **Verification steps:**
  1. `GET /api/v1/health/ready` keys `postgres`, `redis`, `mongo`, `midtrans`, `fcm` (`server.go:420-441`; top level, not wrapped in `data`): correct.
  2. `POST /api/v1/auth/login` (`server.go:83`) returns `{"data":{"user","tokens":{"access_token",...}}}` (`users.go:217`, `httpx.OK`), so `$r.data.tokens.access_token` is correct.
  3. `GET /api/v1/learning/sessions` is in the PARENT group (`server.go:123,128`) and lists by `me(c).ID`. Rina (`parent.rina@demo.temantumbuh.local`, demodata.go:115) owns 8 of the 12 seeded sessions. The check is meaningful.
- **`seed-admin.ps1` parameters** `-Database`, `-Port`, `-Email` (seed-admin.ps1:14-22): correct.
- **Seeder flags** (`create-demo-db`, `migrate -plan`, `migrate`, `reference`, `demo-data -expect-db -expect-port -storage-dir ..\.tools\devstorage-demo`): match `seedcmd.go` usage (57-58) and the parsers. Running from `backend\` is required, and `FindRepoRoot` works from there.
- **Phone:** `android/local.properties` has `temantumbuh.apiBaseUrl=http://127.0.0.1:8080`, so `adb reverse tcp:8080 tcp:8081` is right.

### 3.3 Unsafe or broken steps in the documented seeding block
- **NEW, Medium (blocks the first run, fail-closed).** The block creates the demo Admin with `-Email admin@demo.temantumbuh.local` (local-development.md:88). `seed admin` gives it the default name **`Admin TemanTumbuh`** (seedcmd.go:315), and `seed-admin.ps1` has no `-Name` parameter. `VerifyDemoData` then runs the check "demo account name without (Demo)": `SELECT count(*) FROM users WHERE email LIKE '%@demo.temantumbuh.local' AND name NOT LIKE '%(Demo)'` (demodata.go:1337-1338). It counts that Admin, so **`seed demo-data` fails verification on its first run** and rolls back. The cleanup deletes this run's files, and Mongo is not written. Empty `public\` and `private\` folders remain.
  - The tests do not catch this: their Admin is `admin.uji@test.local` (seed_demo_test.go, `newDemoDB`).
  - The first audit's §12 suggested the same email, so this is a miss carried over from there.
  - This was established by reading the code; nothing was run against a database.
  - **Fix**, either one:
    - (a) doc only (main session): use an Admin email outside the demo domain, for example `admin.demo@temantumbuh.local`;
    - (b) `tt-backend`: restrict that check to `role <> 'ADMIN'`, or to the 8 seeded ids.
- **Low:** the block is a single paste. A failing native command does not stop the next lines. Every later step has its own gate and refuses, but `Read-Host` still prompts. Better: run it step by step and check `$LASTEXITCODE`.
- **Low:** `PtrToStringAuto(SecureStringToBSTR(..))` (91, 110) never calls `ZeroFreeBSTR`, so the plaintext stays in that PowerShell process's memory until the window closes. `seed-admin.ps1` frees it correctly. If the final `Remove-Item Env:SEED_PASSWORD` line is skipped, the variable stays in that window. The doc requires a dedicated window, which limits this.
- `Remove-Item Env:STORAGE_DIR` is safe: the gate then compares with `./storage` (that is, `backend\storage`) and always refuses `devstorage-local`/`devstorage` regardless.

## 4. Test evidence

### 4.1 Harness isolation, re-confirmed before running [V]
- `harness_test.go:126-194`: its own embedded PostgreSQL 16 on **55432**, `RuntimePath` = `os.MkdirTemp` folder, cache = `TT_TEST_PG_CACHE`.
- `checkEmbeddedURL` (72-82) refuses any host other than localhost/127.0.0.1 or any port other than 55432. `runDemoDataAt` calls it (seed_demodata_test.go:96-100), and so does `runSeed` (seedcmd_test.go:30-36).
- Every `demo-data` invocation goes through `runDemoDataAt`, which:
  - **fatals if no RepoRoot is injected** (93-95);
  - injects an env map (`Getenv`), so the process environment is never read;
  - injects a `fakeLearning` through `OpenLearning`, so `seed.OpenMongoLearning` is never called by tests (grep).
- Storage is `t.TempDir()` + `.tools/devstorage-demo` (`demoRepo`). Redis is miniredis. `TestAPIStartupProcess` uses an allow-listed env (apistartup_test.go:69-132: `MONGO_URI=`, `REDIS_URL=`, temp `STORAGE_DIR`, guarded `DATABASE_URL`).
- Other `seedcmd.Run` callers (seed_demo_test.go:295, seedcmd_test.go:39/452) run `admin`/`demo`/`migrate`, never `demo-data`.
- References to 5432 are refusal inputs only.
- **Conclusion:** no test path reaches a real database, Mongo, Redis or `.tools/devstorage-*`.

### 4.2 Commands run by this reviewer [V]
These ran in PowerShell, from `C:\1.PROJECT\MobileApp\backend`. Each shell first ran `foreach ($n in 'DATABASE_URL','MONGO_URI','MONGO_DB','REDIS_URL','STORAGE_DIR','SEED_PASSWORD') { Remove-Item "Env:$n" -ErrorAction SilentlyContinue }; $env:GOPROXY='off'; $env:TT_TEST_PG_CACHE='C:\1.PROJECT\MobileApp\.tools\pgcache'`, and all six variables were confirmed unset.

| Command | Actual result |
|---|---|
| `go vet ./...` | exit 0, no output |
| `go test ./internal/app -run 'DemoData' -count=1 -v` | `ok github.com/temantumbuh/backend/internal/app 43.840s`, exit 0. 9/9 PASS: TestDemoDataRefusals (19 subtests, 9.42s), InTransactionDatabaseGate, ExistingEmailRefused, IdempotentAndConsistent (run 1 inserts as in the first audit, run 2 inserts 0 everywhere, Mongo 0/0), CreateDatabase, RollbackRemovesFiles, StorageGate, FindRepoRoot, RerunOnLaterDate (run 2 at +9 days: every count 0, Mongo 0/0) |
| `go test ./internal/app -run 'TestDemoDataStorageGate\|TestDemoDataFindRepoRoot' -count=1 -v` | `ok ... 25.277s`. Subtests `valid`, `invalid`, `command`, `link_named_devstorage-demo_into_devstorage-local` and `link_as_the_private_area`: **all PASS, none SKIP** (junctions, see §1.2) |
| `go test ./... -count=1` | exit 0: `ok internal/app 222.990s`, `ok internal/config 0.645s`, `ok internal/notify 0.863s`, `ok internal/payment 1.520s`, `ok internal/platform 1.469s`; the other packages have no test files (`internal/seed` and `internal/seedcmd` are covered through `internal/app`) |
| `powershell -NoProfile -File docs\setup\scripts\demo-api.ps1 -Check` (from `C:\Users\Thienny`) | exit 0. It printed `HTTP_ADDR 127.0.0.1:8081`, `DATABASE_URL postgres://***@127.0.0.1:5432/temantumbuh_demo?sslmode=disable`, `MONGO_DB temantumbuh_demo`, `REDIS_URL redis://127.0.0.1:6379/1`, `STORAGE_DIR C:\1.PROJECT\MobileApp\.tools\devstorage-demo`, `WORKERS_ENABLED false`, the 9 unset variables, `storage exists False` and "CHECK ONLY ... nothing started, no connection made." |
| same with `-Port 8080` / `-RedisDb 0` | exit 3 / exit 3, with the REFUSED messages |
| caller's `DATABASE_URL` and working directory after the three runs | unchanged |
| Scratch probes (outside the repository) | §1.3: `EqualFold` long-s = true; NTFS keeps both folders; the real `CheckDemoStorageDir` accepted a long-s junction into a fake `devstorage-local` |

### 4.3 Reported by others, not re-run here
- [R-B] `tt-backend`: `go vet` passes; `go test ./...` all ok (`internal/app` 220.5s); the link tests ran with junctions.
- [R-M] main session:
  - `go vet` exit 0; `-run DemoData -v` 9/9, 67.0s;
  - `demo-api.ps1 -Check` exit 0, `-Port 8080` exit 3, `-RedisDb 0` exit 3;
  - an inherited Midtrans key is removed and an inherited `MONGO_DB=temantumbuh` is overridden.

  The last two (Midtrans key removal and the `MONGO_DB` override) were not re-run with injected values here. They are confirmed by code reading of lines 69-79.

## 5. Remaining risks (ranked)

No Critical or High issue was found. No finding requires a protected-contract change.

| # | Severity | Location | Issue | Impact | Fix | Owner |
|---|---|---|---|---|---|---|
| 1 | **Medium** | `docs/setup/local-development.md:88` with `backend/internal/seedcmd/seedcmd.go:315`, `backend/internal/seed/demodata.go:1337-1338` | The documented demo Admin `admin@demo.temantumbuh.local` is named `Admin TemanTumbuh` and fails the "(Demo)" name check | The first `seed demo-data` run fails verification and rolls back (fail-closed, nothing corrupted, empty `public`/`private` folders left) | Use an Admin email outside `@demo.temantumbuh.local`, or exclude `role='ADMIN'` from the check | main session (doc) or `tt-backend` |
| 2 | Low | `seedcmd.go:670-675` (`samePath`), `761-776` (`checkPlainDirs`), `840` (returns `got`) | Unicode `EqualFold` accepts a differently named folder (for example U+017F), which may be a junction into `devstorage-local`. Reproduced in scratch | New demo files in the main storage, only through deliberate setup. No overwrite, and rollback is limited to new keys | After the comparison, return the canonical `approvedRes` (or require byte equality after `EvalSymlinks` normalisation, or ASCII-only folding). Apply `checkPlainDirs`/`Lstat` to the returned path | `tt-backend` |
| 3 | Low | `docs/setup/local-development.md:76`, `docs/setup/scripts/demo-api.ps1:69-70,107` | "Your shell is not changed" holds only for `powershell -File`. A direct invocation, even with `-Check`, rewrites the caller's environment and working directory | Later commands in that window target the demo stores, or lose their Midtrans/FCM variables | Say "only with `powershell -File`", or detect a non-isolated run and refuse | main session |
| 4 | Low | `demodata.go:1329-1342` (`VerifyDemoData`) | Checks apply to **all** rows of demo-domain users or demo teachers, not only seeded rows (generalises L-05; see §6) | Once QA has used the demo API, reruns can fail for ever (fail-closed) | Restrict the checks to seeded ids (`DEMO-` orders already are) | `tt-backend` |
| 5 | Low | `seedcmd.go:869` → `892` | TOCTOU between the gate and `MkdirAll`/`Put`; storage does not re-check | A junction planted inside that window is followed | Re-run `checkPlainDirs` inside `OpenStorage`, just before `NewLocalStorage` | `tt-backend` |
| 6 | Low | `docs/setup/scripts/demo-api.ps1:47-51` | Reparse check on the leaf only; `.tools`, `public` and `private` are not checked at API start | Demo uploads could follow a junction created after seeding | Check the same four paths as `checkPlainDirs` | main session |
| 7 | Low | `docs/setup/local-development.md:80-93, 91, 110` | One paste block with no stop on failure; the BSTR is not zero-freed | Confusing failures; the plaintext stays in a dedicated window's memory | Run step by step with `$LASTEXITCODE` checks; use `ZeroFreeBSTR` as `seed-admin.ps1` does | main session |
| 8 | Low | `demo-api.ps1` | Inherits `CORS_ORIGINS`, token TTLs, `PAYMENT_EXPIRY_MINUTES`, `PG*`, `GO*` | Not placement-relevant; worst case is a refusal to start or changed session settings | Optionally clear or pin them | main session |
| 9 | Low (open from the first audit) | L-01, L-03, L-04, L-06, L-07, L-08, L-09, L-10, L-11 | Unchanged; see §6 | | | |

## 6. L-05 and L-10 recommendations, and notes on L-03, L-06, L-09

### L-05: availability invariant, and its wider form (#4)
- **Current state [V]:** unchanged. `VerifyDemoData` (1329-1334) checks every booking of every demo-domain teacher against that teacher's *current* `teacher_availability`. Availability is added only when the teacher has none (606-625). `putAvailability` (`consultations.go:231-235`) deletes and reinserts with random ids. The same "all rows, not seeded rows" scope applies to more checks, each of which a normal QA action can break:
  - **"demo account name without (Demo)"** (1337): the Admin in #1; a demo user renaming their profile; any new `@demo.temantumbuh.local` account.
  - **"demo material title without [DEMO]"** (1339): **a demo teacher creating or renaming a material in Teacher web QA.**
  - **"demo meeting URL"** (1341): **a demo teacher confirming the WAITING_CONFIRMATION booking with a real https meeting URL** (`consultations.go:780-794`).
  - **"payout amount differs from its commissions"** (1317-1320): **an Admin rejecting the PENDING demo payout.** `decidePayout` sets REJECTED and clears `payout_id` (`finance.go:468-471`), so the amount no longer equals the sum, which is 0.
  - **Availability:** a demo teacher removing a weekday that a demo booking uses.
- **First run:** not affected (fresh database, except #1).
- **Immediate idempotency rerun:** not affected, because no API has touched the data.
- **Repeated QA:** does not interfere with QA itself (the API never runs `VerifyDemoData`). But after any of the actions above, **every later rerun fails and rolls back.**
- **Rerun failure / inconsistent data:**
  - it causes rerun failure, fail-closed: the transaction is rolled back and this run's new files are deleted;
  - it does not cause inconsistent data;
  - a failed rerun leaves empty `public`/`private` folders only.
- **Safe to defer: yes**, under conditions C1 to C5 below.

### L-10: entitlement `ON CONFLICT DO NOTHING` without a target
- **Current state [V]:** unchanged (demodata.go:867-878). The commission (878) is inserted even when the entitlement insert affected 0 rows. `VerifyDemoData` (1310-1311) cannot detect a PAID `DEMO-` order without an entitlement.
- **When it triggers:** only when the demo entitlement row is *missing* at seed time **and** the same `(parent, material)` already has another entitlement. That needs a real purchase through the API before the seeder first inserted the demo row.
- **First run:** not affected on a fresh database.
- **Immediate rerun:** not affected (conflict on the demo id; `n=0` and the commission id already exists).
- **Repeated QA:** cannot be triggered through the demo API. `demo-api.ps1` removes the Midtrans keys, so checkout returns 503 `PAYMENT_NOT_CONFIGURED` (`commerce.go:240,787,828,914`). The only `INSERT INTO entitlements` in `internal/app` is `fulfilMaterial` (`commerce.go:549`), which runs only after a verified payment. Even after a QA action, a rerun hits the existing demo entitlement id and changes nothing.
- **Rerun failure / inconsistent data:** neither, while the conditions below hold. It becomes reachable only if the demo API ever gets Midtrans keys, or if rows are deleted by hand.
- **Safe to defer: yes**, under C1 to C5.

### Deferral conditions (L-01, L-05/#4 and L-10)
L-05/#4, L-10 and L-01 can be deferred if **all** of the following hold:

1. **C1.** Fix #1 first, or create the Admin with an email outside `@demo.temantumbuh.local`. Otherwise run 1 cannot succeed.
2. **C2.** Seed **exactly twice, back to back**: run 1, then the idempotency rerun. Between them there is **no demo API start**, no other `seed` command and no change to the Admin set (L-01). The rerun may be on a later day (M-02 fixed), but the same session is simplest.
3. **C3.** **Never rerun `demo-data` once QA has touched the data**: any login that changes data, or any Teacher/Admin action through the demo API. If the data must be reset, **recreate the whole demo environment instead of rerunning**:
   - drop `temantumbuh_demo` (there is no drop command; a manual, approved step);
   - drop the MongoDB database `temantumbuh_demo`;
   - empty `.tools\devstorage-demo`;
   - then `create-demo-db` → `migrate` → `reference` → Admin → `demo-data` ×2.

   Recreating only PostgreSQL is not enough: the Mongo documents have the same deterministic ids, so `$setOnInsert` would keep the old documents with the first run's dates, and old files would stay orphaned in storage.
4. **C4.** The demo API runs only through `demo-api.ps1` (Midtrans/FCM unset) and never with Midtrans keys (L-10).
5. **C5.** If a rerun is attempted anyway and fails verification, treat that as "QA has touched the data" and apply C3. Do not edit rows by hand to make it pass.

### L-03: Mongo host not checked
- **State [V]:** unchanged (seedcmd.go:862-868). There is no local-host check on `MONGO_URI`; only `MONGO_DB` is pinned.
- **Impact:** first run, QA and reruns are unaffected as long as the documented `mongodb://127.0.0.1:27017` is used (local-development.md:89).
- **Risk:** a remote URI with a database named `temantumbuh_demo` would be written.
- **Deferrable:** yes, with a manual check of the URI.

### L-06: `localhost` in `.env.example`
- **State [V]:** unchanged (`backend/.env.example:47`, `localhost`). The demo doc and the script use `127.0.0.1`.
- **Impact:** cosmetic; both pass the local-address gate. No effect on runs or QA.

### L-09: stale doc comment
- **State [V]:** unchanged (`backend/cmd/seed/main.go:1-12` does not list `create-demo-db`/`demo-data`); the usage text in seedcmd.go:57-58 does.
- **Impact:** documentation only.

## 7. Final verdict: PASS WITH FOLLOW-UPS

- **M-01 to M-04 are fixed in the code and docs** for every accidental misconfiguration examined. The tests pass in an isolated harness, including the junction cases and the +9-day rerun.
- **One Medium follow-up must be resolved before the first run will succeed:** #1, the demo Admin's email/name against the "(Demo)" check. It is a blocker for success, not for safety: the failure is fail-closed.

**The first demo database creation and seeder run are safe when:**
1. #1 is resolved. Simplest: create the demo Admin with an email outside `@demo.temantumbuh.local`, or have `tt-backend` exclude ADMIN from the name check.
2. Every command runs in a dedicated PowerShell window from `C:\1.PROJECT\MobileApp\backend`, step by step, checking each exit code, with:
   - `APP_ENV=development`;
   - `DATABASE_URL` pointing at `127.0.0.1:5432/temantumbuh_demo`;
   - `MONGO_URI=mongodb://127.0.0.1:27017`, `MONGO_DB=temantumbuh_demo`;
   - `-storage-dir ..\.tools\devstorage-demo`, typed exactly, in ASCII;
   - `STORAGE_DIR` unset;
   - `SEED_PASSWORD` typed hidden by the human.
3. `.tools\devstorage-demo` either does not exist or is a plain folder, and no junction or link exists under `.tools` (a quick `Get-ChildItem -Force ..\.tools | Select Name, Attributes` without reading contents). No other process creates links in `.tools` during the run (#2, #5).
4. The `temantumbuh_utf8` row-count snapshot is taken before and after (the acceptance criterion; still NOT VERIFIED, nothing has been run).
5. `demo-data` is run exactly twice back to back (C2). The second run must print 0 for every count. After that, C3 to C5 apply.
6. The demo API starts only with `powershell -File docs\setup\scripts\demo-api.ps1`, after `-Check` (#3), and never with Midtrans keys.
