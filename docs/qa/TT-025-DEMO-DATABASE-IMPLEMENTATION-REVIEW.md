# TT-025 Demo database seed: independent implementation review and safety audit

- **Date:** 2026-11-25
- **Reviewer:** `tt-reviewer` (independent; read-only)
- **Task:** `.collaboration/tasks/TT-025-demo-database-seed.md`
- **Report path:** chosen by the human (approved exception to `docs/qa/` ownership).

> **No database, data or implementation file was changed by this review.** The seeder was not run in any form (`seed demo-data`, `seed create-demo-db`, `migrate`, `reference`, `admin`, `demo`); no `go run ./cmd/seed`; no database was created, dropped or migrated; nothing connected to PostgreSQL :5432, MongoDB :27017, Redis :6379, `.tools/devstorage-local` or `.tools/devstorage-demo`. No running process was stopped. The only file created is this report. The only commands run were `go vet ./...` and `go test` (embedded PostgreSQL on :55432 in a temp folder, see §9).

Status legend: PASS / WARNING / FAIL / NOT VERIFIED.

## 1. Summary of the implementation

`seed demo-data` (new) fills a separate demo environment with marked, already-settled demo history:

- **Command layer:** `backend/internal/seedcmd/seedcmd.go` `demoData`, lines 693-785. It checks its inputs in this order:
  1. `CheckDemoInput`: `-expect-db` must be `temantumbuh_demo`, `-expect-port` must be set, and `APP_ENV` must be `development`.
  2. `SEED_PASSWORD`, against the registration password rule.
  3. `MONGO_URI` is set, and `MONGO_DB` is exactly `temantumbuh_demo`.
  4. `checkDemoStorageDir`.
  5. `openChecked`, a read-only status check: connected database, port, local address, UTF8, fully migrated schema.
  6. Only then does it open MongoDB (connect and ping only).
  7. It runs one PostgreSQL transaction (`seed.DemoData`).
  8. On rollback, it deletes the files this run wrote.
  9. After the commit, it writes MongoDB (`seed.WriteDemoLearning`).
- **`seed create-demo-db`** (seedcmd.go:795-868):
  - `DATABASE_URL` must name `temantumbuh_demo`.
  - It connects to a maintenance database (default `postgres`) and checks the port and a local address.
  - It runs `CREATE DATABASE temantumbuh_demo TEMPLATE template0 ENCODING 'UTF8'`, with the name taken from a constant.
  - It is a no-op when the database exists as UTF8, and refuses when it exists with another encoding.
- **Data layer:** `backend/internal/seed/demodata.go`.
  - IDs are deterministic UUIDv5 values (`DemoID`, fixed namespace plus a stable key).
  - Every insert uses `ON CONFLICT DO NOTHING`.
  - Safety steps run before the first write: an advisory lock, then `current_database()` is checked inside the transaction, then an ACTIVE Admin, the reference data and the reserved emails are checked.
  - The data set:
    - 8 users;
    - teacher profiles and verifications;
    - 4 services and their availability;
    - 16 materials, with placeholder files written through `platform.Storage`, plus moderation records and audit entries;
    - 20 orders with payments (provider `DEMO_SEED`), entitlements, subscriptions, 6 bookings, 2 reviews, 3 refunds, 15 commissions, 2 payouts and 2 reports;
    - about 123 notifications, with no outbox rows.
  - The data is checked in the same transaction by `VerifyDemoData` (13 SQL invariants plus "no outbox rows").
- **MongoDB:** `backend/internal/seed/demodata_mongo.go`.
  - `OpenMongoLearning` itself refuses any database other than `temantumbuh_demo`.
  - Writes are `UpdateOne({_id}, {$setOnInsert}, upsert)` only, on `learning_sessions` and `learning_events`.
- **Files:** `demodata_files.go` makes a one-page "DEMO" PDF and a "DEMO" PNG cover.
- **Tests:** `backend/internal/app/seed_demodata_test.go`, 6 tests.

## 2. Files examined

**New or changed for TT-025.** Their modification time is 2026-11-25; there is no Git, so this list is based on mtime and is not a diff:
- `backend/internal/seed/demodata.go`, `demodata_files.go`, `demodata_mongo.go`;
- `backend/internal/seedcmd/seedcmd.go`;
- `backend/internal/app/seed_demodata_test.go`;
- `backend/README.md`, `backend/.env.example`;
- `docs/database/demo-data.md`, `docs/database/erd.md`.

**Other files checked:**
- **No 2026-11-25 change:**
  - `backend/cmd/seed/main.go` (mtime 2026-11-21);
  - `backend/internal/seed/seed.go` (2026-11-21);
  - `backend/internal/platform/{migrate_gate.go, storage.go, db.go, devdb.go, migrate_status.go, cache.go}` (2026-11-21 or earlier);
  - `backend/internal/learning/store.go` (2026-10-22);
  - `backend/migrations/*` (2026-10-22/23).
- **Changed earlier:** `backend/internal/app/commerce.go` and `finance.go` (mtime 2026-11-24 22:07, which is TT-022, before TT-025 was created).
- **Read for comparison:** `consultations.go`, `materials.go`, `admin.go`, `teachers.go`, `server.go` (`settingInt`), `workers.go`, `uploads.go`, `internal/notify/notify.go`, `internal/config/config.go`.
- **Script:** `docs/setup/scripts/seed-admin.ps1`. It exists: it builds `cmd/seed` offline, runs a read-only `migrate -plan` preflight, reads the password hidden twice and passes it only through `SEED_PASSWORD`, then restores the environment.
- **Test harness:** `harness_test.go`, `seedcmd_test.go`, `seed_demo_test.go`, `devdb_test.go` (helpers), `apistartup_test.go`.

**Not found:**
- A demo section in `docs/setup/local-development.md` (the grep for `demo-data` / `devstorage-demo` matched nothing in `docs/setup/`). It is owned by the main session and still pending.
- `.tools/devstorage-demo` does not exist yet.

## 3. PostgreSQL isolation: PASS

| Check | Status | Evidence |
|---|---|---|
| Name pinned before connecting | PASS | `CheckDemoInput` (migrate_gate.go:55-66) refuses any `-expect-db` other than `temantumbuh_demo` and any `APP_ENV` other than `development`. There is no override flag |
| Connected server checked before the transaction | PASS | `openChecked` → `CheckTarget` (migrate_gate.go:74-91) checks `current_database()`, the port and a local address, and that the database is UTF8. `CheckCompat` checks that the schema is fully migrated |
| Checked again inside the transaction before any write | PASS | demodata.go:388-400. Only `SET LOCAL lock_timeout` and `pg_advisory_xact_lock` run before `current_database()` is compared; neither writes. Tested by `TestDemoDataInTransactionDatabaseGate`, which calls `seed.DemoData` directly on a non-demo database: it refuses, no rows are written and storage is not opened |
| `DATABASE_URL` → `temantumbuh_utf8` | PASS | With `-expect-db temantumbuh_demo`, `CheckTarget` refuses because the connected database differs (test case "connected to another database"). With `-expect-db temantumbuh_utf8`, the command refuses before connecting (test case "other expect-db") |
| No DELETE/TRUNCATE; UPDATEs only on rows the seeder owns | PASS | There is no DELETE or TRUNCATE. There are only two UPDATEs: `materials.sales_count` where `id = mid(key)` (demodata.go:874), and `material_files` where `material_id` is a demo material (demodata.go:651). Every other statement is `INSERT ... ON CONFLICT DO NOTHING` |
| `create-demo-db` creates only that name | PASS | The SQL uses the constant `platform.DemoDatabase`; no user input reaches it (seedcmd.go:860). The URL must name `temantumbuh_demo` (815), the maintenance database cannot be the demo database (818), and the port and address are checked (834-839). It is a no-op if the database exists as UTF8 and refuses LATIN1 (tested) |
| Isolation from `temantumbuh_utf8` in the same cluster | PASS (by design) | `CREATE DATABASE` is a cluster-level statement and writes nothing into other databases. The main session's row-count snapshot of `temantumbuh_utf8` before and after (acceptance criterion) is still NOT VERIFIED, because nothing has been run |

## 4. MongoDB isolation: PASS, with warnings

| Check | Status | Evidence |
|---|---|---|
| Where the database name comes from | PASS | It comes only from `MONGO_DB` (seedcmd.go:712). The URI path is not used to pick the database: `c.Database(db)` is used (demodata_mongo.go:43) |
| Refusal at every entry point | PASS | Checked by the CLI (seedcmd.go:716-718: unset or `temantumbuh` → exit 3, tested) and again inside `OpenMongoLearning` (demodata_mongo.go:32-34), the only constructor of `MongoLearning` (its fields are unexported). `WriteDemoLearning` takes a `LearningWriter` interface, so it cannot reach a database by itself |
| Writes only insert | PASS | `insertIfMissing` sends `UpdateOne({_id: id}, {$setOnInsert: fields}, upsert=true)` (demodata_mongo.go:58). An existing document is never changed, and nothing is ever deleted. Collections: `learning_sessions` and `learning_events`, the same ones `internal/learning/store.go:87` uses |
| Documents match what the app writes | PASS | The bson tags come from `learning.Session` and `learning.Event`. `_id` is a UUID string. `attempted`, `completed` and `content_id` hold `learning_contents` ids, as `AddEvent` writes them (store.go:112-147). OBJECT events use `mode: SIMULATED`. There are no GESTURE events (tested) |
| Opened only after every gate | PASS | `OpenLearning` is called after `openChecked` (seedcmd.go:723-728). Every refusal test asserts `lw.opened == 0`. A failing ping stops the run before the PostgreSQL transaction ("nothing was changed") |
| Mongo host is local | WARNING | The `MONGO_URI` host is never checked; the PostgreSQL target, by contrast, must be local. A remote URI would be accepted as long as `MONGO_DB=temantumbuh_demo` (see §10, L-03) |
| Ordering: written after the PostgreSQL commit | WARNING | If MongoDB fails, PostgreSQL is already complete; the command exits 1 and says to rerun (seedcmd.go:764-767). A rerun is safe: PostgreSQL inserts 0 rows and MongoDB fills in only the missing `_id`s. **But** a rerun on a different day computes the missing documents with the new `now`, so a session written in run 1 can get events whose times belong to run 2, possibly after its `ended_at` (L-04). PostgreSQL does not reference MongoDB, so there are no dangling foreign keys |
| The demo API uses the demo Mongo database | WARNING | When `MONGO_DB` is unset, `config.go:81` defaults to `temantumbuh`, the **main** Mongo database. A demo API started without `MONGO_DB=temantumbuh_demo` would read and write demo parents' sessions in the main Mongo database. This concerns the run procedure, not the seeder (M-03) |

## 5. Storage isolation: WARNING

| Check | Status | Evidence |
|---|---|---|
| Files go through the storage interface | PASS | `putFile` uses `platform.Storage.Put`/`Open` (demodata.go:631-657). `LocalStorage.Put` creates random keys with `O_CREATE\|O_EXCL`, so it never overwrites anything. Keys are validated by `ValidKey`, so traversal through a key is impossible (storage.go:24-27, 42-67) |
| Rollback deletes only this run's files | PASS | `res.NewFileKeys` holds only keys returned by `Put` in this run, and `Delete` refuses invalid keys (seedcmd.go:751-757, storage.go:76-85). Tested by `TestDemoDataRollbackRemovesFiles`, which injects a trigger failure and finds 0 files, 0 rows and no advisory lock afterwards |
| Name check | PASS | `filepath.Base(filepath.Abs(dir)) == "devstorage-demo"` (seedcmd.go:674). `Abs` cleans the path, so `..\.tools\devstorage-demo\..\devstorage-local` becomes `...\devstorage-local` and is **refused**. The comparison is case-sensitive, so `DevStorage-Demo` is refused (fail-closed) |
| Relation to `STORAGE_DIR` | PASS / WARNING | The dir is refused when it equals, is inside or contains `STORAGE_DIR`; on Windows the paths are lowercased first (seedcmd.go:653-662, 684-686; tested). **But** only the `STORAGE_DIR` of the seeding shell is compared. When it is unset, the default is `./storage` (677-679), not the real main folder `.tools/devstorage-local` |
| Nothing can land in `.tools/devstorage-local` | **WARNING** | `-storage-dir ..\.tools\devstorage-local\devstorage-demo` has base name `devstorage-demo` and passes when `STORAGE_DIR` is unset or points elsewhere. `.env.example` explicitly allows "or unset". Files would then be created in `.tools/devstorage-local/devstorage-demo/{public,private}/`. No existing file can be overwritten or deleted (random names, `O_EXCL`), but the main storage tree gets a demo subfolder. Any folder of that name anywhere on disk (for example `C:\devstorage-demo`) is also accepted (M-01) |
| Symlinks / junctions | WARNING | `filepath.Abs` does not resolve links (no `EvalSymlinks`). A junction named `devstorage-demo` that points at `devstorage-local` would pass and place new random-named files inside the main storage. This needs deliberate setup (L-02) |
| No folder created on refusal | PASS | `NewLocalStorage` (which runs `MkdirAll`) is called only inside the transaction, after every gate. Tests check that the folder does not exist after refusals |

## 6. Demo data vs business rules: PASS, with notes

The seeder was compared line by line with the real code paths.

| Rule | Status | Evidence |
|---|---|---|
| commission = gross × rate / 10000 (integer); commission + net = gross; rate from `platform_settings` (default 2000) | PASS | demodata.go:496-502 uses the same SQL as `settingInt` (server.go:392-398). The formula at demodata.go:1189/1207 is the same as `earnCommission` (commerce.go:540-543). Verified in the transaction and in the test |
| Material commission EARNED at fulfilment; `sales_count` +1 only when the entitlement is inserted; refund `sales_count` -1 | PASS | Mirrors `fulfilMaterial` (commerce.go:547-571) and `onRefunded` (647-658). The refunded order gets no increment, so the net change is 0. The test asserts `sales_count` = active entitlements and a sum of 9 |
| Consultation commission PENDING at payment, EARNED at COMPLETED, VOID at teacher REJECTED (with a refund REQUESTED by the teacher, order still PAID) | PASS | Matches `fulfilConsultation` (commerce.go:634), `finishBooking` (consultations.go:873-876) and `cancelBookingTx` (591-609, including the reason "Booking rejected: …" and `requested_by` = teacher). REJECTED only from WAITING_CONFIRMATION (consultations.go:808-813) is respected. No NO_SHOW rows, so ADR 0005 is not involved |
| Refund COMPLETED → order and payment REFUNDED, entitlement revoked, commission VOID, `completed_at` | PASS | Matches `onRefunded` exactly (revoked_at = completed_at = commission VOID time). PAID → REFUNDED is a reachable transition. In reality it happens only through a Midtrans refund webhook; see the honesty row below |
| Refund REQUESTED on a PAID order, entitlement still active | PASS | Matches `requestRefundTx` (finance.go:19-39), including the REFUND_REQUESTED Admin fan-out and its dedupe key |
| Payout PROCESSED_SIMULATED owns only PAID_OUT commissions, amount = sum of their net; PENDING payout = EARNED net sum; no commission both refunded and paid out | PASS | The membership rule matches `adminCreatePayout` (finance.go:366) and `decidePayout` (444-465). The builder returns an error if a voided commission would be in a payout (demodata.go:1149-1151). Checked in the transaction and in the test (Ani's refunded m03 commission is VOID before the payout, so it is excluded) |
| Orders, payments, bookings and subscriptions use reachable states with consistent timestamps | PASS | Unpaid orders have no `paid_at` and EXPIRED/FAILED/CANCELLED orders are terminal. The unpaid CANCELLED booking mirrors `parentCancelBooking` plus `cancelPendingOrder`. `hold_expires_at` is NULL on every non-pending booking. Subscriptions use the plan's `duration_days`, read from the database (ACTIVE: started 10 days ago; EXPIRED: ended 15 days ago, with reminder and expiry notifications using the `workers.go` dedupe keys). Material purchases happen while the material is APPROVED. The UNPUBLISHED m16 buyer keeps download access (tested through the API) |
| Bookings within availability, no overlap, reviews only on COMPLETED | PASS | Slots are generated from the weekly availability in Asia/Jakarta. Past bookings have ended and future ones start more than 24 hours ahead. The exclusion constraint is enforced by the database at insert, and the test checks for no overlap. Reviews are written only on COMPLETED bookings (verified) |
| Material moderation, rejection reason, audit action names | PASS | `ADMIN_APPROVED/REJECTED/UNPUBLISHED` set `rejection_reason` as materials.go:896-900 does. The audit actions `TEACHER_VERIFIED`, `MATERIAL_ADMIN_*`, `MATERIAL_FEATURED`, `USER_SUSPENDED`, `REPORT_RESOLVED`, `PAYOUT_CREATED` and `PAYOUT_PROCESSED_SIMULATED` match teachers.go:430, materials.go:908/968, admin.go:232/311 and finance.go:397/475 |
| No claim of Midtrans success | PASS | `payments.provider='DEMO_SEED'`, with `provider_status`, `payment_type` and `provider_txn_id` NULL. There are 0 `payment_events` and 0 outbox rows (verified). The texts that would name Midtrans say "riwayat demo (tanpa Midtrans)": PAYMENT_SUCCESS (demodata.go:809), REFUND_APPROVED (934), PAYMENT_REFUNDED (899) and the FAILED Admin text (815). The payout text keeps "SIMULASI". Note: the REFUNDED order represents a refund that, in the real flow, only Midtrans could complete; it is clearly marked as demo history |
| Markings | PASS | Emails `@demo.temantumbuh.local`, names ending in "(Demo)", titles starting with `[DEMO]`, order codes `DEMO-`, provider `DEMO_SEED`, meeting URLs `https://example.invalid/demo-` (all verified) |

## 7. Idempotency: PASS for a same-day rerun, WARNING otherwise

- **Proven by a test:** `TestDemoDataIdempotentAndConsistent` runs the command twice.
  - The row counts per table are equal after run 1 and run 2 (every `public` base table).
  - The files on disk, the Mongo sessions and the Mongo events are equal.
  - The `users` table checksum is unchanged, so no password or account was changed.
  - Run 2 reports 0 inserts everywhere (actual output in §9). Doubled `sales_count` or commissions are ruled out by the count and sum assertions.
- **IDs:** `uuid.NewSHA1(namespace, "tt-demo-data:"+key)` gives version-5 UUIDs. Application rows use version-4 or `gen_random_uuid()` ids, which have a different version nibble, so a collision with a real row is impossible. Existing demo emails with a different id or role are refused, never taken over (tested).
- **Rows changed by users through the demo API:** not overwritten. Every insert is `ON CONFLICT DO NOTHING`, and availability is added only when the teacher has none.
  - Example: a booking cancelled or rescheduled, or a refund approved, stays as the user left it.
  - Exception: `material_files` gets a new key if its file is missing from demo storage (demodata.go:638-652). This is an intended repair of a demo-owned row.
- **Never deletes or overwrites non-seeder data** in the demo database. PASS.
- **Dates are fixed at the first run.** Documented. Future bookings become past CONFIRMED/WAITING bookings over time, and the active subscription expires after the plan duration (the real workers will act on them: reminders, expiry).
- **WARNING M-02.** A rerun on a different calendar day inserts duplicate BOOKING_CONFIRMED notifications.
  - The dedupe key and the notification id include `start.Format(RFC3339)` (demodata.go:1100-1102), and `start` is recomputed from the new `now` by `demoSlot`.
  - So 3 new notifications are added (rina ×2, budi ×1) on each new day the command is rerun.
  - The test does not catch this: both runs use `time.Now()` on the same day, and `Options.Now` is never set to a later time.
- **WARNING L-01.** The Admin fan-out (`notifyAdmins`, demodata.go:352-359) covers every ACTIVE Admin at run time. If Admins are added later, a rerun back-fills historical Admin notifications for them, so the "second run changes nothing" claim holds only while the Admin set is unchanged. If the oldest Admin is suspended, `b.admin` changes. Audit and moderation ids do not include the actor, so this causes no duplicates.
- **WARNING L-05.** `VerifyDemoData` checks every booking of a demo teacher against the current availability (demodata.go:1327-1332). If a demo teacher later replaces their availability through the API, every following rerun fails verification and rolls back. This is fail-closed, so nothing is corrupted, but reruns become impossible.

## 8. Security

| Item | Status | Evidence |
|---|---|---|
| Hardcoded credentials | PASS | None in the seeder. The test password `Seedpass123` exists only in test code |
| `SEED_PASSWORD` handling | PASS | Read only from the environment and checked with `auth.ValidatePassword`. The `-password` flag is refused. The password is hashed once (bcrypt). Output prints only emails, roles, statuses, the Admin id and the storage path. Tests assert the password is never printed. Note (Low, L-07): all 8 demo accounts share the same hash |
| Production gate | PASS | `APP_ENV=development` is required (`test` and `production` are refused, tested). There is no other config path |
| Duplicate accounts | PASS | `checkAccounts` (demodata.go:507-523), case-insensitive, refuses if a reserved email belongs to another id or role (tested; the other account is unchanged) |
| FK validity | PASS | Every reference is to rows inserted earlier in the same transaction or to reference and Admin rows read at the start. The database enforces the FKs at insert, and the test passes |
| Redis cache mixing | WARNING (M-04) | The seeder never touches Redis. A demo API that shares Redis database index 0 with the main API would share the `tt:v1:*` public cache keys: catalogue, categories, teacher lists. Each API could then serve the other database's cached public data. Using a separate index is documented only as a comment in `.env.example:44-45`; nothing enforces it |
| Suggested commands | WARNING | `.env.example:46` uses `localhost` and `seed-admin.ps1` uses `127.0.0.1`. Both pass the local-address check (`::1` or `127.*`), but using `127.0.0.1` everywhere avoids IPv6/IPv4 surprises on Windows (L-06). `seed-admin.ps1` exists and is safe to reuse with `-Database temantumbuh_demo -Port 5432`: it runs a read-only preflight first, and its password input is hidden. The demo section of `docs/setup/local-development.md` that the run procedure relies on does not exist yet |
| External calls from demo rows | WARNING (L-08) | `POST /admin/orders/{id}/reconcile` on a `DEMO-` order would call the Midtrans Status API when keys are configured (a read call, and it fails). An Admin approving a REQUESTED demo refund leaves it APPROVED for ever, because no webhook will come. Both are documented in `demo-data.md` or the task log |

## 9. Tests run and results

### Harness safety evidence (read before running)
- `harness_test.go:126-194`, `TestMain`:
  - starts its **own** embedded PostgreSQL 16 on port **55432** (`testPGPort`), with `RuntimePath` set to a new `os.MkdirTemp("", "tt-pg-runtime")` folder, so the data directory is a temp folder;
  - the binary cache is `TT_TEST_PG_CACHE` (here `.tools/pgcache`; binaries only);
  - every connection uses `localhost:55432`;
  - `checkEmbeddedURL` (72-82) refuses any other host or port, and every `runSeed`/`runDemoData` call goes through it.
- **`temantumbuh_demo` in tests:** it is created and dropped *inside the embedded cluster* through `testDB.Pool`, which is the embedded server (`newNamedTestDatabase`, 86-95; `dropDB`, devdb_test.go:172).
- **seedcmd never reads the process environment in tests:** `Options.Getenv` is an injected map (seed_demodata_test.go:71-78). In that map `MONGO_URI` is `mongodb://mongo.test.invalid:27017`, but it is never dialled because `OpenLearning` is replaced by an in-memory `fakeLearning`. `seed.OpenMongoLearning` and `learning.OpenMongo` are not called by any test (grep).
- **Redis:** miniredis (`harness_test.go:183`; `platform_test.go` uses `miniredis.RunT`).
- **Storage:** `t.TempDir()/devstorage-demo` and `t.TempDir()` for `newEnvOn`.
- **The only subprocess:** `TestAPIStartupProcess`. It gets an explicit, allow-listed environment (apistartup_test.go:69-132): `DATABASE_URL` checked by `checkEmbeddedURL`, `REDIS_URL=`, `MONGO_URI=`, `STORAGE_DIR` set to a temp folder, and inherited keys refused.
- **References to port 5432:** only refusal cases and pure function inputs (`TestEmbeddedURLGuard`, gate unit tests); nothing connects to them.
- **Conclusion:** no path by which a test could reach PostgreSQL :5432, MongoDB :27017, Redis :6379 or the `.tools/devstorage-*` folders was found, even with environment variables set. As a further precaution, the variables were cleared anyway.

### Commands (PowerShell, `backend/`)
Each command was run in a fresh shell, after:
`foreach ($n in 'DATABASE_URL','MONGO_URI','MONGO_DB','REDIS_URL','STORAGE_DIR','SEED_PASSWORD') { Remove-Item "Env:$n" -ErrorAction SilentlyContinue }; $env:GOPROXY='off'; $env:TT_TEST_PG_CACHE='C:\1.PROJECT\MobileApp\.tools\pgcache'`

| Command | Actual result |
|---|---|
| `go vet ./...` | exit 0, no output |
| `go test ./internal/app -run 'DemoData' -count=1 -v` | `ok github.com/temantumbuh/backend/internal/app 49.384s`. PASS: TestDemoDataRefusals (19 subtests, 13.52s), TestDemoDataInTransactionDatabaseGate (2.08s), TestDemoDataExistingEmailRefused (2.33s), TestDemoDataIdempotentAndConsistent (5.02s), TestDemoDataCreateDatabase (0.80s), TestDemoDataRollbackRemovesFiles (2.53s) |
| `go test ./internal/app -run 'TestDemoDataIdempotentAndConsistent' -count=1 -v` (to capture the insert counts) | PASS (5.34s). Run 1: `administrative_audit_logs 26, commissions 15, consultation_bookings 6, consultation_services 4, entitlements 10, files 29, material_files 29, materials 16, moderation_records 58, notifications 123, order_items 20, orders 20, payments 20, payouts 2, refunds 3, reviews 2, subscriptions 2, teacher_availability 11, teacher_profiles 4, teacher_verifications 4, user_reports 2, users 8; mongo learning_sessions 12, learning_events 88`. Run 2: every table 0; `mongo learning_sessions 0, learning_events 0` |
| `go test ./... -count=1` | exit 0: `ok internal/app 228.487s`, `ok internal/config 0.310s`, `ok internal/notify 0.400s`, `ok internal/payment 0.815s`, `ok internal/platform 1.385s`; the other packages have no test files (including `internal/seed`, `internal/seedcmd`, `internal/learning`: covered only through `internal/app`) |

Not run, by instruction: any seeder command, any database creation or migration, and any connection to the primary services.

## 10. Risks and issues (ranked)

No Critical or High issue was found. Nothing found requires a protected-contract change.

| ID | Severity | Location | Issue | Impact |
|---|---|---|---|---|
| M-01 | Medium | `backend/internal/seedcmd/seedcmd.go:666-691` | The storage gate accepts **any** folder named `devstorage-demo`. It is compared only with the `STORAGE_DIR` of the seeding shell, which defaults to `./storage` when unset. The plan asked for an exact dedicated path | `..\.tools\devstorage-local\devstorage-demo` (or any other location) passes when `STORAGE_DIR` is unset, which `.env.example` allows, so demo files land inside the main storage tree. Nothing existing is overwritten or deleted |
| M-02 | Medium | `backend/internal/seed/demodata.go:1100-1102` (with `demoSlot`, 996-1019) | The BOOKING_CONFIRMED dedupe key and id include the slot start, which is recomputed from `now` | A rerun on a different day inserts 3 duplicate notifications, which breaks the "a second run changes nothing" criterion. The test does not cover it (same-day runs; `Options.Now` is not varied) |
| M-03 | Medium | `backend/internal/config/config.go:81, 86`; missing demo section in `docs/setup/local-development.md` | The demo **API** defaults to `MONGO_DB=temantumbuh` and `STORAGE_DIR=./storage`, and nothing makes it refuse the main stores | If the demo API is started with incomplete variables, demo parents' learning sessions are written into the **main** Mongo database, and uploads land in a non-demo folder |
| M-04 | Medium | `backend/.env.example:44-45` (documentation only) | Redis cache keys are not namespaced per database | A demo API on the same Redis index as the main API serves the other database's cached public catalogue. Cache-aside is self-healing only after the TTL expires or an invalidation runs |
| L-01 | Low | `demodata.go:352-359` | The Admin fan-out depends on the current Admin set | A rerun after adding an Admin back-fills historical notifications |
| L-02 | Low | `seedcmd.go:670` | No `filepath.EvalSymlinks`; a junction or symlink named `devstorage-demo` is followed | New random-named files could land in the link target |
| L-03 | Low | `seedcmd.go:712-718`, `demodata_mongo.go:31-44` | The `MONGO_URI` host is not checked to be local, unlike PostgreSQL | A remote Mongo with a database named `temantumbuh_demo` would be written |
| L-04 | Low | `seedcmd.go:764-767`, `demodata.go:1255-1291` | Mongo is written after the PostgreSQL commit; on a rerun the missing documents get times from the new `now` | After a partial Mongo failure followed by a rerun on another day, event times can be inconsistent with their session (cosmetic) |
| L-05 | Low | `demodata.go:1327-1332` | The availability invariant is checked against the current availability of demo teachers | Reruns fail and roll back for ever after a demo teacher edits their availability through the API |
| L-06 | Low | `backend/.env.example:46` | `localhost` in the suggested `DATABASE_URL`, while `seed-admin.ps1` uses `127.0.0.1` | Inconsistent; both pass the gate |
| L-07 | Low | `seedcmd.go:733`, `demodata.go:533-535` | All 8 demo accounts share one `SEED_PASSWORD` hash | Acceptable for a local demo; should be documented |
| L-08 | Low | (documented) | Reconcile and refund completion on `DEMO-` orders need Midtrans | Reconcile on a `DEMO-` order makes an external read call when keys are set; an approved demo refund stays APPROVED |
| L-09 | Low | `backend/cmd/seed/main.go:1-9` | The doc comment does not list `create-demo-db` or `demo-data` | Stale documentation |
| L-10 | Low | `demodata.go:867-878` | Entitlement `ON CONFLICT DO NOTHING` without a target: if a demo parent already owns the material through a real order, the demo entitlement is skipped but the demo commission is still inserted | Edge case only after API use; `VerifyDemoData` does not detect a PAID order without an entitlement |
| L-11 | Low | `demodata.go:695` | AUDIO and VIDEO materials get a PDF MAIN placeholder | Reported by the implementer; downloads work, but the type does not match the file |

## 11. Recommended fixes (not applied)

- **M-01 (`tt-backend`):**
  - Require the resolved path to equal one exact demo folder: either `<repo>/.tools/devstorage-demo`, derived from the executable's working directory, or an explicit `-confirm-storage-dir` repeating it.
  - Refuse when any ancestor is named `devstorage-local`, `devstorage` or `storage`.
  - Refuse when `STORAGE_DIR` is unset unless a `-main-storage-dir` is given for the overlap check.
  - Add `filepath.EvalSymlinks` on the existing parts of the path (also fixes L-02).
  - Add tests for `<tmp>\devstorage-local\devstorage-demo` and for a junction.
- **M-02 (`tt-backend`):**
  - Build the BOOKING_CONFIRMED dedupe key from the booking id plus a stable token (or the `start_at` stored in the existing booking row) instead of the recomputed start.
  - Add a test that runs twice with `Options.Now` set to different days and asserts equal counts.
- **M-03 (main session, plus `tt-backend` if a guard is wanted):**
  - Write the demo section of `docs/setup/local-development.md` with a complete, explicit environment for the demo API: `DATABASE_URL`→`temantumbuh_demo`, `MONGO_DB=temantumbuh_demo`, `STORAGE_DIR=..\.tools\devstorage-demo`, a separate `REDIS_URL` index, its own `HTTP_ADDR`, and `MIDTRANS_*` empty.
  - Optionally, as a protected change that needs approval, have the API refuse to start when it is connected to `temantumbuh_demo` and `MONGO_DB` or `STORAGE_DIR` is not the demo one.
- **M-04:** use `REDIS_URL=redis://127.0.0.1:6379/1` for the demo API (documentation). Namespacing cache keys per database would be a protected cache-contract change.
- **L-01:** fan out only to the Admins that existed at the first run (for example, skip `notifyAdmins` when the notification for `b.admin` already exists), or document the behaviour.
- **L-03:** apply the same local-host check to `MONGO_URI` as to PostgreSQL.
- **L-05:** limit the availability check to bookings the seeder inserted in this run (track ids), or to `DEMO-` bookings whose availability rows still have demo ids.
- **L-06:** use `127.0.0.1` in `.env.example`.
- **L-09:** update the doc comment in `cmd/seed/main.go`.
- **L-10:** use `ON CONFLICT (parent_id, material_id) DO NOTHING` and skip the commission when no entitlement was inserted (mirroring `fulfilMaterial`), or extend `VerifyDemoData` to detect a PAID `DEMO-` material order without an entitlement.

## 12. Commands that would later be used to run the seeder safely (NOT executed)

These are for the human or main session, after approval. They assume devstack PostgreSQL on 127.0.0.1:5432 and a MongoDB on 127.0.0.1:27017. Use a fresh PowerShell window; type the password only in your own terminal.

```powershell
# 0. (main session) snapshot row counts of temantumbuh_utf8 first (read-only query), keep the output.
cd C:\1.PROJECT\MobileApp\backend
$env:APP_ENV = 'development'
$env:DATABASE_URL = 'postgres://postgres:postgres@127.0.0.1:5432/temantumbuh_demo?sslmode=disable'
Remove-Item Env:STORAGE_DIR -ErrorAction SilentlyContinue   # or set it to the MAIN folder ..\.tools\devstorage-local (see M-01)
# 1. create the database (exactly temantumbuh_demo, UTF8)
go run ./cmd/seed create-demo-db -expect-db temantumbuh_demo -expect-port 5432
# 2. schema + reference data
go run ./cmd/seed migrate -plan -expect-db temantumbuh_demo -expect-port 5432
go run ./cmd/seed migrate      -expect-db temantumbuh_demo -expect-port 5432
go run ./cmd/seed reference    -expect-db temantumbuh_demo -expect-port 5432
# 3. Admin (hidden password input)
powershell -File ..\docs\setup\scripts\seed-admin.ps1 -Database temantumbuh_demo -Port 5432 -Email admin@demo.temantumbuh.local
# 4. demo data (SEED_PASSWORD typed hidden by the human, never in chat)
$s = Read-Host 'Demo password' -AsSecureString
$env:SEED_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
$env:MONGO_URI = 'mongodb://127.0.0.1:27017'
$env:MONGO_DB  = 'temantumbuh_demo'
go run ./cmd/seed demo-data -expect-db temantumbuh_demo -expect-port 5432 -storage-dir ..\.tools\devstorage-demo
# 5. idempotency check: run step 4 again THE SAME DAY; every "inserted" count must be 0 (see M-02)
Remove-Item Env:SEED_PASSWORD
# 6. (main session) snapshot temantumbuh_utf8 again and compare with step 0.
# 7. demo API in its OWN shell: DATABASE_URL -> temantumbuh_demo, MONGO_DB=temantumbuh_demo,
#    STORAGE_DIR=..\.tools\devstorage-demo, REDIS_URL=redis://127.0.0.1:6379/1, HTTP_ADDR=127.0.0.1:8081,
#    MIDTRANS_* empty, JWT_SECRET set (see M-03 / M-04).
```

Notes:
- Do not run step 4 with `-storage-dir` pointing anywhere inside `.tools\devstorage-local` (M-01).
- Do not start the demo API without `MONGO_DB` and `STORAGE_DIR` (M-03).

## Verdict

**Approve with follow-ups.** PostgreSQL isolation, the MongoDB write semantics, rollback file cleanup, money and state consistency, demo markings and same-day idempotency are implemented and verified by tests that run only against the embedded server. Before the first real run, M-01 and M-03 should be resolved (or the run done exactly as in §12). M-02 should be fixed or documented before claiming full idempotency.
