# TT-026: Demo API readiness and testing

- **Status:** IN_PROGRESS (steps 1 audit + preflight done; step 1 task file approved; step 2 awaits approval)
- **Assigned:** main session / `tt-qa-runner` (later, for the report)
- **Created:** 2026-11-28

## Objective
Run the backend API against the demo environment from TT-025 (PostgreSQL and MongoDB `temantumbuh_demo`, Redis `/1`, `.tools\devstorage-demo`, port 8081) and verify it with read-only requests, as preparation for Android testing on demo data.

## Scope
In scope:
- The demo API uses only the demo stores: PostgreSQL `temantumbuh_demo`, MongoDB `temantumbuh_demo`, Redis index 1, storage `.tools\devstorage-demo`, `127.0.0.1:8081`, workers off, no Midtrans, no FCM, its own random JWT secret. It is started only with `docs/setup/scripts/demo-api.ps1`.
- The primary API on port 8080 (and its databases `temantumbuh_utf8`, MongoDB `temantumbuh`, Redis `/0`, `.tools\devstorage-local`) is never stopped, changed, restarted or called by this task.
- First test round: **only unauthenticated GET endpoints** (list below).
- Login (`POST /auth/login`, which writes a `refresh_tokens` row in `temantumbuh_demo`, `backend/internal/app/users.go:64`) and every operation that changes data (POST, PUT, PATCH, DELETE, registration, checkout, booking, uploads, notification read) each need a **separate approval** by the human.
- After the GET round, a read-only before/after snapshot comparison of `temantumbuh_demo`, `temantumbuh_utf8`, MongoDB `temantumbuh_demo` and `temantumbuh` is mandatory.
- Android testing on demo data starts only after the API testing is finished, and needs its own approval (see "Android connection" under Known risks).

Out of scope: code changes, schema, migrations, seeds, database writes or resets, Android/web rebuilds, production, anything on the primary API.

Each step needs its own approval; approval of one step is not approval of the next.

## Files allowed to modify
- This task file and its row in `.collaboration/TASK_BOARD.md` (main session).
- Later, with approval: one new QA report in `docs/qa/` (`tt-qa-runner`).

No source code, configuration, schema, migration, seed or script changes.

## Files NOT allowed to modify
Everything else, in particular `backend/`, `web/`, `android/` (including `android/local.properties`), `docs/setup/scripts/demo-api.ps1`, `docs/api/`, `docs/database/`, migrations and seeds.

## Dependencies
- TT-025 Phases 1–4 done (verified read-only 2026-11-28): `temantumbuh_demo` MANAGED (`0001_init`), 1 Admin (`admin@temantumbuh.local`) + 8 demo accounts, 12 learning sessions / 88 events in MongoDB `temantumbuh_demo`, 29 files in `.tools\devstorage-demo`.
- Running: devstack PostgreSQL 127.0.0.1:5432 and Redis 127.0.0.1:6379, MongoDB service 127.0.0.1:27017, primary API on 8080 (PID 31272, untouched).
- Human approvals per step (see Plan).

## Audit and preflight results (2026-11-28, read-only)

Configuration (`docs/setup/scripts/demo-api.ps1`, `backend/internal/config/config.go`, `backend/cmd/api/main.go`):

| Target | Result | Evidence |
|---|---|---|
| PostgreSQL `temantumbuh_demo` | PASS | Fixed in the script (lines 32, 58), read back and checked (73–80); the API refuses to start unless the schema is MANAGED and UTF8 (`cmd/api/main.go:48`) |
| MongoDB `temantumbuh_demo` | PASS | `MONGO_DB` set and checked (line 81); overrides the config default `temantumbuh` (`config.go:81`) |
| Redis `/1` | PASS | Index 0 refused (lines 42, 82). Redis db1 was empty (0 keys); db0 (primary) holds 6 keys |
| Storage `.tools\devstorage-demo` | PASS | Fixed path; refused if it overlaps `devstorage-local` or is a junction; the default `./storage` never applies |
| Port 8081 | PASS | 8080 refused; binds `127.0.0.1:8081`; port free |
| Workers off | PASS | `WORKERS_ENABLED=false` (config default is true) |
| Midtrans / FCM | PASS | All variables removed: checkout returns 503 `PAYMENT_NOT_CONFIGURED`, push is recorded as SKIPPED |
| JWT | PASS | Random 48-byte secret per start, never printed; tokens of the primary API are not valid on the demo API and vice versa |
| `demo-api.ps1 -Check` | PASS | exit 0 |

Read-only behaviour of GET (code level): a scan of all 68 GET handlers and their first-level helpers found no PostgreSQL write. The auth middleware writes nothing; rate limiters are in memory. The only GET side effect is cache-aside into Redis db1. This scan is heuristic (two call levels), so the before/after snapshot comparison is the actual proof.

## Plan (each step needs separate approval)
1. Task file and board row. **Done 2026-11-28.**
2. Read-only "before" snapshots (PostgreSQL demo and primary, MongoDB demo and primary, Redis db sizes, demo storage listing); start the demo API in the background with `powershell -NoProfile -File docs\setup\scripts\demo-api.ps1`; check the startup log (`schema ok database=temantumbuh_demo`, `listening 127.0.0.1:8081`, workers off) and `GET /api/v1/health/ready`.
3. Unauthenticated GET round against `http://127.0.0.1:8081` (list below), then "after" snapshots and comparison.
4. Only with separate approval: login and authenticated GETs. The demo passwords are known only to the human and are never sent in chat, so the human logs in (Android app or a terminal snippet run by the human).
5. Only with separate approval: Android connection to the demo API (option a or b below), then Android testing.
6. QA report in `docs/qa/` by `tt-qa-runner`; main session checks the acceptance criteria and sets DONE.

## Unauthenticated GET endpoints (step 3)

| Method and endpoint | Purpose | Expected demo data |
|---|---|---|
| GET `/api/v1/health` | Liveness | 200 `{"status":"ok"}` |
| GET `/api/v1/health/ready` | Dependencies | postgres up, redis up, mongo up, midtrans `not_configured`, fcm `not_configured` |
| GET `/api/v1/learning/categories` | Learning categories | 4 |
| GET `/api/v1/learning/contents` (per category) | Learning content | 51 in total (NUMBER, LETTER, VOCABULARY, OBJECT) |
| GET `/api/v1/categories` | Marketplace categories | 4 active |
| GET `/api/v1/materials` | Marketplace catalogue | 11 APPROVED materials titled `[DEMO]`, 3 featured; DRAFT, PENDING, REJECTED, UNPUBLISHED not listed |
| GET `/api/v1/materials/:id`, `/materials/:id/preview` | Material detail and preview | Cover URL `http://localhost:8081/api/v1/files/public/…` |
| GET `/api/v1/teachers` | Teacher list | 3 verified teachers (Ani, Bayu, Citra); Dimas (PENDING) not listed |
| GET `/api/v1/teachers/:id`, `/teachers/:id/reviews`, `/teachers/:id/slots` | Teacher profile, reviews, slots | Ani 1 review, Bayu 1, Citra 0 |
| GET `/api/v1/subscription-plans` | Plans | 1: "Bulanan", Rp49.000, 30 days |
| GET `/api/v1/files/public/:name` | Cover file | PNG "DEMO" placeholder |

Also expected: an authenticated-only endpoint called without a token returns 401 in the standard error envelope.

## Authenticated GET endpoints (step 4, separate approval)

| Role | Endpoints | Expected demo data |
|---|---|---|
| Parent rina | `/me`, `/me/orders`, `/me/library`, `/me/subscription(s)`, `/me/bookings`, `/notifications`, `/notifications/unread-count`, `/learning/sessions` | 12 orders, 6 materials in the library, subscription EXPIRED, 4 bookings, 11 unread notifications, 8 sessions (1 open) |
| Parent budi | same | 8 orders, 3 materials in the library, subscription ACTIVE, 2 bookings, 5 unread, 4 sessions |
| Parent sari | same | everything empty (empty states) |
| Parent dodi | login | SUSPENDED: login refused |
| Teacher | `/teacher/dashboard`, `/materials`, `/services`, `/availability`, `/bookings`, `/earnings/*`, `/payouts`, `/reviews` | Ani: 6 materials, 2 services, 2 bookings, 1 payout; Bayu: 5, 1, 2, 1; Citra: 5, 1, 2, 0; Dimas: PENDING, empty |
| Admin | `/admin/dashboard`, `/users`, `/teachers`, `/materials`, `/orders`, `/refunds`, `/payouts`, `/bookings`, `/reports`, `/audit-logs`, `/integrations` | 9 users, 20 orders, 3 refunds, 2 payouts, 2 reports (1 OPEN), 26 audit logs |

## Expected output
- Demo API running on 127.0.0.1:8081 against the demo stores only.
- Recorded results of every GET in steps 3 (and 4 if approved), with status codes and the demo data seen.
- Before/after snapshot comparison for all four databases.
- QA report in `docs/qa/`.

## Acceptance criteria
- [ ] The startup log shows `database=temantumbuh_demo`, state MANAGED, `addr=127.0.0.1:8081`, workers off; `/health/ready` shows postgres, redis and mongo up, midtrans and fcm not configured.
- [ ] Every unauthenticated GET in the list returns the expected status and the expected demo data.
- [ ] `temantumbuh_demo`: identical row counts and checksums before and after the GET round.
- [ ] `temantumbuh_utf8`: identical to the TT-025 baseline (`utf8-baseline-p4.txt`) before and after.
- [ ] MongoDB `temantumbuh_demo` (12/88) and `temantumbuh` (18/69, 0 demo ids) unchanged.
- [ ] `.tools\devstorage-demo` (29 files) and `.tools\devstorage-local` unchanged.
- [ ] The primary API (8080) was not stopped, restarted or changed.
- [ ] No password, token or JWT secret was printed or written to a file.
- [ ] No POST/PUT/PATCH/DELETE was sent without a separate approval.

## Test requirements
- `powershell -NoProfile -File docs\setup\scripts\demo-api.ps1 -Check` (exit 0) before the start.
- GET requests with `curl.exe` to `http://127.0.0.1:8081/api/v1/...` only.
- Snapshots with the read-only scratchpad tools from TT-025 (`pgsnap`, `pgq`, `mongosnap`, `mongorefs`, `redisinfo`; PostgreSQL sessions use `default_transaction_read_only=on`, MongoDB/Redis tools issue read commands only).

## Review required
No code changes, so no code review. `tt-qa-runner` writes the QA report. A review becomes mandatory if any later step needs a code or contract change.

## Known risks
1. **Login is a write.** Every authenticated GET needs `POST /auth/login`, which inserts a `refresh_tokens` row in `temantumbuh_demo`. The demo and demo-Admin passwords are known only to the human; they are never requested in chat.
2. **Android connection.** `android/local.properties` has `temantumbuh.apiBaseUrl=http://127.0.0.1:8080` (the primary API via `adb reverse`), and demo cover URLs use `PUBLIC_BASE_URL=http://localhost:8081`. The phone was not connected to adb at audit time. Options, each needing approval:
   - (a) set `apiBaseUrl` to `http://127.0.0.1:8081`, rebuild, `adb reverse tcp:8081 tcp:8081` (changes a gitignored local config);
   - (b) no rebuild: `adb reverse tcp:8080 tcp:8081` plus `adb reverse tcp:8081 tcp:8081`; the phone then uses only the demo API, while the primary API keeps running on the PC.
3. **Inherited variables (low).** `demo-api.ps1` does not set `ACCESS_TOKEN_TTL_MINUTES`, `REFRESH_TOKEN_TTL_DAYS`, `CORS_ORIGINS`, `PAYMENT_EXPIRY_MINUTES`; they come from the launching shell. None of them points at primary data.
4. **Degraded start (low).** If MongoDB or Redis is down, the API still starts (learning endpoints 503, cache off) instead of failing. The demo database names are fixed, so no primary data is reachable.
5. **Heuristic read-only proof.** The GET write scan covers two call levels; the before/after snapshots are the real check.
6. The demo API's JWT secret changes on every start, so demo sessions do not survive a restart (intended).

## Work log
- 2026-11-28, main session: read-only audit of `demo-api.ps1`, `config.go`, `cmd/api/main.go`, router (`server.go`), auth middleware, rate limiter, cache; GET write scan; Redis db0/db1 sizes (read-only tool); port and process check (8080 = primary API PID 31272, 8081 free); adb reverse (no device); read-only demo data summary per account. Nothing started, stopped or changed.
- 2026-11-28, main session: task file and board row created (approved step 1).
- 2026-11-28, main session, step 2 (approved): read-only "before" snapshots in `scratchpad\tt026\before\` (`snap-all.ps1`: pgsnap demo + utf8, mongosnap, redisinfo key names only, SHA256 listing of both storage folders); identical to the TT-025 end state. `demo-api.ps1 -Check` exit 0; demo API started in the background (log `scratchpad\tt026\demo-api.log`): `schema ok database=temantumbuh_demo state=MANAGED applied=[0001_init]`, `listening addr=127.0.0.1:8081 env=development midtrans_production=false`, Midtrans and FCM not configured, no Redis/Mongo warning, no worker start. `GET /health` 200 `{"status":"ok"}`; `GET /health/ready` 200, postgres/redis/mongo up, midtrans/fcm `not_configured`. Demo API PID 4756 (parent `go run` 35104); primary API PID 31272 unchanged.
  - Finding: the API creates the learning indexes on start (`backend/internal/learning/store.go:88-95`: `parent_id_1_started_at_-1`, `session_id_1_created_at_1`, `type_1_sim_kind_1_sim_label_1`, TTL `created_at_1` 365 days) in MongoDB `temantumbuh_demo`; sizeOnDisk 86016 → 167936, documents unchanged (12/88). The same indexes already exist in `temantumbuh`. Not anticipated in the audit above. The TTL index removes events older than 365 days; the demo events are at most ~13 days old.
  - Deviation: one `GET /api/v1/health` was sent to the primary API on 8080 to confirm it was still running (handler returns a constant, no database access). The scope above says the primary API is not called by this task; recorded here.
  - After-start comparison: PostgreSQL demo and utf8, Redis db0/db1 (db1 still 0 keys), both storage folders identical to "before"; MongoDB differs only by the index sizeOnDisk above.
- 2026-11-28, main session, step 3 (approved): unauthenticated GET round, only `http://127.0.0.1:8081`, no request to 8080. Snapshots `scratchpad\tt026\s3-before\` and `s3-after\`; raw responses in `scratchpad\tt026\responses\`. Query parameters taken from the handlers (`catalog.go`, `materials.go`, `teachers.go`) and `docs/api/api.md`.
  - Results: `/health` 200; `/health/ready` 200 (postgres/redis/mongo up, midtrans/fcm `not_configured`); `/learning/categories` 200, 4; `/learning/contents?category=` NUMBER 11, LETTER 26, VOCABULARY 8, OBJECT 6 (= 51); without `category` 422 `VALIDATION_ERROR` with `details.category` (contract); `/categories` 200, 4 MARKETPLACE; `?type=LEARNING` 4; `/materials` 200, 11 APPROVED `[DEMO]` materials, `meta.total` 11, covers on `http://localhost:8081/api/v1/files/public/…`; `?featured=true` 3; `/teachers` 200, 3 VERIFIED (Ani 5.0/1, Bayu 4.0/1, Citra 0/0), Dimas not listed, no email/phone fields; `/subscription-plans` 200, 1 "Bulanan" Rp49.000/30 days; `/simulation/config` without token 401 `UNAUTHENTICATED` (route needs PARENT, `server.go:124`; contract says PARENT).
  - Comparison: PostgreSQL demo and utf8, both storage folders, MongoDB document counts and demo ids: identical. Redis db1 0 → 10 cache-aside keys (`tt:v1:…`, expected for GET); db0 unchanged (6). Log: 17 GET, 0 non-GET, 0 ERROR. Primary API PID 31272 unchanged. No sensitive data in the responses (scan for emails, `password`, `token_hash`, bcrypt prefix: none).
  - Observations (no bug found): all 11 materials have `has_preview=false` (the demo seed writes MAIN and COVER files only); `"[DEMO] Cerita Hewan di Kebun"` has price 0 and `subscription_eligible=true`; the error envelope omits `details` when empty (`httpx.go:24`, `omitempty`), matching the contract examples where `details` is per-field.

- 2026-11-28, main session, step 4 (approved, read-only): authentication readiness audit, report `docs/qa/TT-026-AUTHENTICATION-TEST-READINESS.md`. No login, no write.
- 2026-11-29, main session, step 5A preparation (approved): login helper `scratchpad\tt026\login-rina.ps1` (Rina only, 8081 only, saves only the access token with a user-only ACL, logs the refresh token out at once) and GET script `get-rina.ps1` (GET only, 8081 only, router check, JSON parsed in memory, only the PDF and a summary written). The human's Rina login returned 401 (demo password from TT-025 Phase 4 unknown); nothing was written (`refresh_tokens` 0).
- 2026-11-29, main session (approved by the human): password reset of the 8 PARENT/TEACHER demo accounts in `temantumbuh_demo` with a scratchpad tool (one transaction, bcrypt cost 12, token_version +1, refresh tokens revoked: 0 existed; Admin excluded). Before/after: only `users.password_hash` and `token_version` of the 8 changed; every other store identical. Report `docs/qa/TT-026-DEMO-PASSWORD-RESET.md`. Observation: the primary `refresh_tokens` grew 14 → 15 at 15:03:46 from the web Admin session refresh on the primary API (not caused by this task). Step 5A (Rina) not run yet.
- 2026-11-29, main session, step 5A (approved, Rina only): the human ran `login-rina.ps1`, then `get-rina.ps1` ran. Demo API log: 1 login (200), 1 logout (204), 16 GET, no refresh, no other write. 16/16 PASS, but the two 403 checks compared the status only: the PS 5.1 error body was read as empty, so the `FORBIDDEN` code is verified statically only (F1, test tool). Snapshot `s5a-after` vs `reset-after`: demo `refresh_tokens` 0 → 1 (Rina, revoked by the logout), Redis db1 +2 public cache keys; users rows and every other store identical. `tokens\rina.token` deleted. Report `docs/qa/TT-026-PARENT-RINA-AUTH-TEST.md`. Stopped here; other accounts not tested.
- 2026-11-29, main session (approved): F1 **FIXED / VERIFIED OFFLINE**. This was a defect in the test helper, not in the backend.
  - **Cause:** under PS 5.1, revision 1 read the 403 body as 0 bytes after the `WebException`. `ConvertFrom-Json` turns an empty string into `$null` without an error, so the `if ($j)` body check was skipped.
  - **Fix:** in the scratchpad only.
    - `get-rina.ps1` revision 2 uses `HttpClient`, which reads 4xx bodies in full, and has an exit code that is non-zero on any FAIL.
    - New `rina-validate.ps1` with strict validation: status integer, non-empty body, valid JSON object, the check must return `$true`, 403 needs `error.code -ceq 'FORBIDDEN'`.
    - New mock test `test-rina-validate.ps1`. `audit-get-rina.ps1` adjusted. Revision 1 kept as `get-rina.ps1.v1.bak`.
  - **Mock result:** 35 scenarios, 35 as expected, 0 mismatches. These include the 5 required 403 cases (FORBIDDEN PASS; another code, empty body, broken JSON and 200 instead of 403 all FAIL).
  - **Static audit:** clean.
  - **Not run:** the helper against the real API. The historical step 5A result is unchanged: 403 verified at runtime, `FORBIDDEN` verified statically only.
  - **No side effects:** no HTTP request (demo API log unchanged), no login, logout or refresh, no token; no change to the backend, repository code, databases, storage or configuration.
  - Report `docs/qa/TT-026-PARENT-RINA-AUTH-TEST.md` section 7.
- 2026-11-29, main session, step 5B (approved, Rina only): runtime re-verification of F1.
  - **Preflight (16:47–16:49):** all passed.
    - Demo API PID 4756 on 8081; primary PID 31272 not contacted.
    - `/health` and `/health/ready` 200 on 8081.
    - Helpers present; `get-rina.ps1` is revision 2.
    - Mock test 35/35, 0 mismatches.
    - No old token.
    - Snapshot `s5b-before` taken.
  - **Run (18:25–18:26):** the human ran `login-rina.ps1` and `get-rina.ps1` revision 2.
    - Demo API log: exactly 1 login (200), 1 logout (204) and 16 GET.
    - No refresh, no other POST, no PUT, PATCH or DELETE; no WARN or ERROR.
  - **Results:** 16/16 PASS; exit 0 as reported by the human.
  - **F1 at runtime:** both cross-role GETs returned 403 with a 74-byte JSON object body (`fields=[error]`) and passed the strict check `error.code -ceq 'FORBIDDEN'`.
    - 74 bytes is exactly the backend's `FORBIDDEN` envelope.
    - The code value itself is not stored, by design.
    - F1 is **FIXED and VERIFIED AT RUNTIME**. The step 5A historical result is unchanged.
  - **Snapshot `s5b-after` vs `s5b-before`:**
    - demo `refresh_tokens` 1 → 2 (Rina, revoked by the logout);
    - Redis identical (the cache keys already existed from 5A);
    - users rows, `temantumbuh_utf8`, MongoDB, storage and processes identical;
    - the primary API log was not written since 15:04:04.
  - **Clean-up:** `tokens\rina.token` deleted; folder empty.
  - **Report:** `docs/qa/TT-026-F1-RUNTIME-REVERIFICATION.md`.
  - Stopped here; other accounts not tested.

## Escalation
—

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-28 | main session | Created after the read-only audit and preflight; step 1 approved |
| 2026-11-29 | main session | Demo password reset, step 5A (Rina) and F1 fix (verified offline) recorded in the work log; status stays IN_PROGRESS |
| 2026-11-29 | main session | Step 5B (Rina): F1 verified at runtime; status stays IN_PROGRESS |
