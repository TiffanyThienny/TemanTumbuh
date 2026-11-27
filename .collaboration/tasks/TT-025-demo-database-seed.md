# TT-025: Demo database `temantumbuh_demo` with realistic demo data

- **Status:** IN_PROGRESS
- **Assigned:** main session (coordination, run, visual verification) / `tt-backend` (seed command) / `tt-qa-runner`, `tt-reviewer`
- **Created:** 2026-11-25
- **Approval:** the human approved creating and using a separate database `temantumbuh_demo` (message of 2026-11-25). `temantumbuh_utf8` must not change.

## Objective
Fill a separate demo environment (PostgreSQL `temantumbuh_demo`, MongoDB database `temantumbuh_demo`, storage `.tools/devstorage-demo`) with realistic, clearly marked demo data so the Parent Android app, the Teacher web and the Admin web can be tested with non-empty pages. Only existing schema and features; no business-logic, schema, payment, commission, entitlement or refund change.

## 1. Audit (2026-11-25, from the code)

### Schema (`backend/migrations/0001_init.up.sql`, the only migration)
- **Accounts:**
  - `users`: roles PARENT/TEACHER/ADMIN, status ACTIVE/SUSPENDED.
  - `teacher_profiles`: PENDING/VERIFIED/REJECTED; VERIFIED needs `verified_at` and `verified_by`.
  - `teacher_verifications`.
- **Catalogue:**
  - `categories`: 4 LEARNING plus 4 MARKETPLACE, from `seed reference`: Lembar Kerja, Cerita Bergambar, Lagu & Audio, Video Belajar.
  - `learning_contents`, `simulation_labels`.
  - `materials`: status DRAFT/PENDING/APPROVED/REJECTED/UNPUBLISHED; plus `price`, `subscription_eligible`, `featured`, `sales_count`, `rejection_reason`.
  - `material_files`: MAIN/PREVIEW/COVER, `storage_key`.
  - `moderation_records`.
  - `subscription_plans`: a fresh database gets only "Bulanan", 49.000 / 30 days. The annual plan does not exist there, so C1 is not touched.
- **Consultations:**
  - `consultation_services`, `teacher_availability`.
  - `consultation_bookings`: PENDING_PAYMENT, WAITING_CONFIRMATION, CONFIRMED, REJECTED, CANCELLED, COMPLETED, NO_SHOW, EXPIRED. An exclusion constraint blocks overlapping active bookings.
  - `reviews`: one per booking.
- **Commerce:**
  - `orders`: MATERIAL/SUBSCRIPTION/CONSULTATION.
  - `order_items`: exactly one of material/plan/booking.
  - `payments`: `provider` is free text, default MIDTRANS.
  - `payment_events`: `source` is CHECK-constrained to WEBHOOK/STATUS_CHECK/CREATE/CANCEL.
  - `entitlements`: unique (parent, material).
  - `subscriptions`, `refunds`.
  - `payouts`: PENDING, PROCESSED_SIMULATED, REJECTED.
  - `commissions`: PENDING/EARNED/PAID_OUT/VOID, with `commission_amount + net_amount = gross_amount`.
- **Other:**
  - `notifications` with `notification_outbox`;
  - `user_reports`;
  - `administrative_audit_logs`;
  - `platform_settings`: `commission_rate_bps` = 2000.
- **MongoDB** (`internal/learning/store.go`):
  - `learning_sessions`: `_id`, `parent_id`, `category_codes`, `attempted[]`, `completed[]`, `simulated_events`, `started_at`, `ended_at?`;
  - `learning_events`: ITEM_VIEWED, ITEM_COMPLETED, AUDIO_PLAYED, SIMULATION_RESULT with `mode` SIMULATED.

  The database name comes from `MONGO_DB`.

### Existing demo seed (`seed demo`, `internal/seed/seed.go:Demo`, `internal/seedcmd`)
- It creates one verified teacher (`guru.demo@temantumbuh.local`), one parent (`ortu.demo@temantumbuh.local`), one consultation service and five availability slots.
- It is pinned to `temantumbuh_demo` and needs an ACTIVE Admin there.
- It is **not idempotent**: it refuses when the demo emails exist.
- It creates no materials, orders, sessions or bookings, so it does not fill any page.

### How the real flow creates the rows the demo needs (to mirror exactly, not to change)
`internal/app/commerce.go`:
- On PAID, `applyStatus` calls `onTransition`, which dispatches by order type:
  - **MATERIAL** (`fulfilMaterial`): an entitlement, `sales_count + 1`, a commission EARNED at `commission_rate_bps`, and notifications.
  - **SUBSCRIPTION** (`fulfilSubscription`): a subscription ACTIVE for `duration_days`, stacked after the current one.
  - **CONSULTATION** (`fulfilConsultation`): the booking becomes WAITING_CONFIRMATION. Commission and no-show handling live in `consultations.go` and follow ADR 0004/0005.
- Refund handling is in `onRefunded`.

### What the pages need (minimum to be non-empty)
- **Parent (Android):**
  - Beranda: sessions, upcoming booking, featured APPROVED materials, subscription status.
  - Belajar / Riwayat: sessions.
  - Toko: APPROVED materials across categories.
  - Materi Saya: entitlements.
  - Langganan: plan plus active or expired subscription.
  - Konsultasi: verified teachers with services and availability.
  - Booking list/detail: bookings in several statuses, plus a review.
  - Pesanan: orders in several statuses.
  - Notifikasi: notifications.
- **Teacher (web):**
  - dashboard / earnings: commissions and payouts;
  - materials in every status, with rejection reason;
  - services, availability, bookings, reviews, verification status.
- **Admin (web):**
  - users (both roles, one suspended);
  - teacher verification queue;
  - material moderation queue (PENDING);
  - transactions, refunds (REQUESTED and COMPLETED), payouts, commissions, reports, audit log;
  - integrations and settings.

### Cannot be demonstrated with the current schema or features (reported, not built)
| Need from the request | Why not | Owner |
|---|---|---|
| Child learning profiles aged 3–6 | No child-profile table exists (ADR 0007 target, TT-007 not implemented). Learning activity belongs to the Parent account | needs the human's approval of TT-007 first |
| Per-child progress | same | TT-007 |
| Trial materials, chapters, collections, bundles | ADR 0014 / TT-018 Phase 2 not implemented. Price 0 is only allowed as subscription-only (`materials.go:369`) | TT-018 |
| Real payment through Midtrans Snap | Forbidden for demo data (request §1); no keys configured. Demo orders are written directly as already-settled history and marked as demo (see §2) | — |
| Push notifications | FCM not configured; notifications are in-app only | — |
| Pedagogically real material files | Not allowed (request and TT-024 rules). Files are small placeholders that say "DEMO" and are not learning material | — |

## 2. Seed plan

### Safety (fail closed)
- New `seed` subcommand **`demo-data`**. The existing `seed demo` stays unchanged. The command:
  - needs `APP_ENV=development`, `-expect-db temantumbuh_demo` and `-expect-port`;
  - checks `current_database()` = `temantumbuh_demo` inside the transaction;
  - refuses unless the schema is fully migrated and an ACTIVE Admin exists;
  - refuses unless `MONGO_DB` is exactly `temantumbuh_demo`;
  - refuses unless the storage directory is a dedicated demo directory (exact path given by flag and must not equal `STORAGE_DIR` of the main setup; proposal `.tools/devstorage-demo`).
- Passwords come only from `SEED_PASSWORD`, which is hashed. Nothing is logged or printed except emails.
- A helper creates the database (`CREATE DATABASE temantumbuh_demo TEMPLATE template0 ENCODING 'UTF8'`). It only ever creates that exact name, and is a no-op if it already exists with UTF8. It refuses any other name, and on any port other than the expected one.
- **Idempotent:**
  - deterministic UUIDs (UUIDv5 from a fixed namespace and a stable key), with `ON CONFLICT DO NOTHING` / upserts on natural keys;
  - Mongo upserts by `_id`;
  - storage writes are skipped when the file exists.

  A second run changes nothing, and verification compares counts after each run.
- **Marking:**
  - emails `*@demo.temantumbuh.local`; names end with "(Demo)";
  - material titles start with `[DEMO]`;
  - order codes start with `DEMO-`, and `payments.provider = 'DEMO_SEED'` (never MIDTRANS); no `payment_events` rows, because their sources would claim Midtrans;
  - meeting URLs are `https://example.invalid/demo-...`;
  - notifications have no outbox rows, so no push or email is attempted.

### Data (dates relative to the seed run; one transaction for PostgreSQL)
- **Accounts:**
  - Parents: 4.
    - 1 "rich" parent with everything.
    - 1 subscriber.
    - 1 new parent with no activity, to keep empty states testable.
    - 1 SUSPENDED parent with a reason.
  - Teachers: 4.
    - 3 VERIFIED with different bios, expertise, languages and qualifications.
    - 1 PENDING with a `teacher_verifications` row, for the Admin queue.
  - The Admin is created separately with `seed admin` (existing rule).
- **Materials:** about 16, using the 4 reference marketplace categories.
  - About 11 APPROVED with varied prices (8.000–35.000): some `subscription_eligible`, one subscription-only (price 0), 3 featured.
  - 2 PENDING, 1 DRAFT, 1 REJECTED (with reason) and 1 UNPUBLISHED.
  - Each has a MAIN placeholder file in demo storage (and a COVER where the UI shows one), plus `moderation_records` matching its status history (admin actor).
- **Orders and money**, mirroring `commerce.go` exactly:
  - about 8 MATERIAL PAID orders with entitlements; `sales_count` equals the number of non-revoked paid entitlements per material;
  - commissions EARNED at the rate read from `platform_settings`, using the same integer formula;
  - 1 MATERIAL EXPIRED and 1 FAILED;
  - 1 REFUNDED (refund COMPLETED, entitlement revoked, commission VOID, as in `onRefunded`);
  - 1 PAID order with a refund REQUESTED, for the Admin queue;
  - SUBSCRIPTION: 1 ACTIVE (paid about 10 days ago) and 1 EXPIRED history (another parent);
  - CONSULTATION bookings:
    - 2 COMPLETED in the past, each with a review and a commission whose status follows `consultations.go`;
    - 1 CONFIRMED and 1 WAITING_CONFIRMATION in the future, both PAID;
    - 1 CANCELLED and 1 REJECTED;
    - all non-overlapping inside the teachers' availability;
  - payouts: 1 PROCESSED_SIMULATED covering some EARNED commissions (which become PAID_OUT), and 1 PENDING.
- **Admin data:** 2 user reports (1 OPEN, 1 RESOLVED) and audit-log entries for the verification, moderation and suspension actions.
- **Notifications:** a few per user, matching the events above (types and categories as used by the code).
- **MongoDB `temantumbuh_demo`:**
  - about 12 sessions over the last 14 days for the rich parent and the subscriber, across NUMBER, LETTER, VOCABULARY and OBJECT;
  - one session still open, with no `ended_at`;
  - attempted and completed values reference real `learning_contents` keys or IDs, as the app writes them;
  - matching events; OBJECT simulation events use `mode` SIMULATED;
  - no GESTURE data (deprecated, ADR 0008).

### Not changed
- `temantumbuh_utf8`, its storage and its Mongo database.
- Schema and migrations.
- `internal/app` business logic.
- The API contract.
- The existing `seed demo`.
- Production.

## Files allowed to modify (`tt-backend`)
- `backend/internal/seed/demodata.go` (new) and `backend/internal/seed/demodata_*.go` (new, if split).
- `backend/internal/seedcmd/seedcmd.go` (register `demo-data` and the create-demo-database helper; usage text).
- `backend/internal/app/seed_demodata_test.go` (new).
- `backend/README.md`, `backend/.env.example` (only the demo section), `docs/database/` (a demo-data note).

Main session: this file, `.collaboration/TASK_BOARD.md`, `docs/setup/local-development.md` (demo section), `docs/setup/scripts/demo-api.ps1` (new, M-03/M-04).

## Files NOT allowed to modify
- `backend/migrations/`;
- `backend/internal/app/*.go` (except the new test);
- `internal/payment`, `internal/auth`, `internal/notify`;
- `docs/api/`;
- `web/`, `android/`.

## Acceptance criteria
- [ ] `demo-data` refuses: any database other than `temantumbuh_demo`; a wrong port; `APP_ENV` not development; `MONGO_DB` not `temantumbuh_demo`; a non-demo storage directory; no Admin; no `SEED_PASSWORD`.
- [ ] Running it twice creates no duplicates: the counts per table and collection are equal after run 1 and run 2 (test).
- [ ] All rows are marked as demo (emails, names, `[DEMO]` titles, `DEMO-` order codes, provider `DEMO_SEED`).
- [ ] Money is consistent with the code:
  - commission = gross × rate / 10000 (integer) and commission + net = gross;
  - `sales_count` matches the entitlements;
  - refunded orders have their entitlement revoked and commission VOID;
  - PAID_OUT commissions belong to the processed payout and their sum equals its amount.
- [ ] Bookings respect the exclusion constraint and the teachers' availability; reviews only on COMPLETED bookings.
- [ ] No Midtrans call, no `payment_events`, no notification outbox rows.
- [ ] `go vet ./...` and `go test ./... -count=1` pass.
- [ ] The main database `temantumbuh_utf8` is unchanged (row counts per table before and after, checked by the main session).
- [ ] Parent (Android), Teacher and Admin (web) pages verified visually against the demo API, with real screenshots, or the limitation reported.

## Test requirements
```powershell
# backend/
go vet ./...
go test ./internal/app -run 'DemoData' -count=1
go test ./... -count=1
```

## Run procedure (main session; the human types `SEED_PASSWORD` in their own terminal, never in chat)
1. Snapshot the row counts of `temantumbuh_utf8`.
2. Create `temantumbuh_demo`, then run `seed migrate` (plan, then apply), `seed reference` and `seed admin` against it.
3. Run `seed demo-data` with `MONGO_DB=temantumbuh_demo` and the demo storage directory.
4. Run it a second time to check idempotency.
5. Snapshot `temantumbuh_utf8` again and compare.
6. Start the API against the demo database, smoke-test the endpoints, then check Android and web visually.

## Review required
Yes: seed and data-integrity code, money consistency, safety gates.

## Work log
| Date | Who | Scope | Result |
|---|---|---|---|
| 2026-11-25 | main session | Audit and seed plan (this file) | Done from the code; no database was touched |
| 2026-11-25 | `tt-backend` | Implementation: `seed demo-data`, `seed create-demo-db` | Changed:<br>- new `internal/seed/demodata.go`, `demodata_files.go`, `demodata_mongo.go`;<br>- `internal/seedcmd/seedcmd.go` (subcommands, `Options.OpenLearning`/`Now`, `checkDemoStorageDir`);<br>- new `internal/app/seed_demodata_test.go` (6 tests);<br>- `backend/README.md`, `backend/.env.example` (commented demo section);<br>- new `docs/database/demo-data.md`; `docs/database/erd.md` (one sentence).<br><br>Reported results (not yet independently checked):<br>- `go vet` passes;<br>- `-run DemoData`: 6/6;<br>- `go test ./...`: all ok.<br><br>Run against none of: devstack, real Mongo, `temantumbuh_demo`/`temantumbuh_utf8`.<br><br>Open issues reported:<br>- AUDIO/VIDEO use a PDF placeholder;<br>- reconcile and refund completion on `DEMO-` orders need Midtrans;<br>- notification bodies reworded "riwayat demo, tanpa Midtrans";<br>- dates fixed at the first run;<br>- Redis cache keys are not per database (the demo API needs its own Redis index);<br>- `STORAGE_DIR` interplay;<br>- Admin notification fan-out on rerun;<br>- MongoDB is written after the PostgreSQL commit (rerun on Mongo failure);<br>- stale doc comment in `cmd/seed/main.go`. |
| 2026-11-25 | main session | Human instruction | Audit only, read-only, by `tt-reviewer`. Report at `docs/qa/TT-025-DEMO-DATABASE-IMPLEMENTATION-REVIEW.md`: the human set this path; it is an exception to `docs/qa` ownership. No seeder run, database creation, migration, data change or fix until the human explicitly approves |

| 2026-11-25 | `tt-reviewer` | Read-only implementation review and safety audit, report `docs/qa/TT-025-DEMO-DATABASE-IMPLEMENTATION-REVIEW.md` | Approve with follow-ups; no Critical or High.<br><br>Harness isolation was confirmed before the tests ran: embedded PostgreSQL on 55432 with a URL guard, an injected env map, a fake Mongo, miniredis, temp folders.<br><br>Results:<br>- `go vet` passes;<br>- `-run DemoData -v`: 6/6, including 19 refusal subtests;<br>- `go test ./...`: all ok;<br>- run 2 inserts 0 everywhere.<br><br>Medium findings:<br>- **M-01:** the storage gate checks only the folder name;<br>- **M-02:** the booking-confirmed notification key depends on the run date, so a rerun on another day duplicates 3 rows;<br>- **M-03:** the demo API defaults to `MONGO_DB=temantumbuh` and `./storage`, and the demo setup doc is missing;<br>- **M-04:** the Redis index is shared.<br><br>Low findings: L-01 to L-11. |
| 2026-11-25 | main session | Spot-check of M-01, M-02, M-03 in code | Confirmed:<br>- `seedcmd.go:666-691`: only `filepath.Base` and an overlap check with `STORAGE_DIR`;<br>- `demodata.go:1102`: the dedupe key includes `start`;<br>- `config.go:81,86`: defaults `temantumbuh` and `./storage`;<br>- `docs/setup/local-development.md` has no demo-API section.<br><br>No fix applied; waiting for the human's approval |
| 2026-11-25 | human | Approval | Fixes M-01 to M-04 only. Not approved: Low items, database creation, migration, seeder run, demo API start |
| 2026-11-25 | main session | M-03/M-04 | New `docs/setup/scripts/demo-api.ps1`:<br>- sets every placement variable explicitly in its own process (port 8081, `temantumbuh_demo`, `MONGO_DB=temantumbuh_demo`, `REDIS_URL …/1`, `STORAGE_DIR` = `.tools\devstorage-demo`, workers off);<br>- removes the Midtrans/FCM/`SEED_PASSWORD`/BFF variables;<br>- reads the values back and refuses on mismatch;<br>- refuses port 8080, Redis index 0, a storage path that is not exact or is a reparse point, a busy port;<br>- `-Check` validates and prints without starting anything.<br><br>The primary API config and `config.go` defaults are unchanged. New "Demo environment" section in `docs/setup/local-development.md` (table primary vs demo, seeding steps, start, 5 verification steps, how to tell the APIs apart, phone `adb reverse 8080→8081`).<br><br>Verified with `-Check` only, no start, no connection:<br>- valid config: exit 0;<br>- `-Port 8080`: exit 3;<br>- `-RedisDb 0`: exit 3;<br>- an inherited Midtrans key is removed;<br>- an inherited `MONGO_DB=temantumbuh` is overridden to `temantumbuh_demo`;<br>- the caller's shell is unchanged.<br><br>Checked against the code: routes `/api/v1/auth/login` and `/api/v1/learning/sessions`, the health keys, the `seed-admin.ps1` parameters, demo parent Rina owns 8 seeded sessions. |

| 2026-11-25 | `tt-backend` | M-01, M-02 | Changed:<br>- `seedcmd.go`: `CheckDemoStorageDir` requires the exact `<repo>/.tools/devstorage-demo`;<br>- `FindRepoRoot` (backend/go.mod module + .tools);<br>- `resolvePath` (Abs, Clean, EvalSymlinks on the deepest existing ancestor);<br>- `checkPlainDirs` (refuses junctions and links);<br>- case-insensitive on Windows;<br>- refuses overlap with `devstorage-local`, `devstorage` and `STORAGE_DIR`;<br>- `Options.RepoRoot`;<br>- `demodata.go:1104`: the BOOKING_CONFIRMED key is `booking-confirmed:<id>`, the only run-date-dependent identity found;<br>- tests;<br>- `docs/database/demo-data.md`, `backend/README.md`.<br><br>New tests: `TestDemoDataStorageGate` (traversal, nested, case, junction cases; ran with junctions, symlinks need a privilege), `TestDemoDataFindRepoRoot`, `TestDemoDataRerunOnLaterDate` (+9 days: 0 inserts, table checksums and notification ids identical, Mongo JSON identical). |
| 2026-11-25 | main session | Integration check | Read `CheckDemoStorageDir`/`resolvePath`/`checkPlainDirs`/`FindRepoRoot` (`seedcmd.go:670-841`) and `demodata.go:1104`; they match the handback.<br><br>Ran (`backend/`, with `DATABASE_URL`, `MONGO_*`, `REDIS_URL`, `STORAGE_DIR`, `SEED_PASSWORD` removed, `GOPROXY=off`):<br>- `go vet ./...`: exit 0;<br>- `go test ./internal/app -run DemoData -count=1 -v`: 9/9 PASS, `ok` 67.0s.<br><br>Full suite only by tt-backend: `go test ./...` all ok, `internal/app` 220.5s.<br><br>Docs aligned with M-01:<br>- `backend/.env.example` demo comment: exact path, run from `backend\`, use `demo-api.ps1`; the `localhost` URL is left as is, since L-06 is not approved;<br>- `docs/database/demo-data.md` Markings: BOOKING_CONFIRMED key exception.<br><br>`demo-api.ps1 -Check`: exit 0. |

| 2026-11-25 | `tt-reviewer` | Post-fix read-only re-review, `docs/qa/TT-025-POST-FIX-REVIEW.md` | **PASS WITH FOLLOW-UPS**. M-01, M-02, M-03 and M-04 fixed.<br><br>Run by the reviewer:<br>- `go vet`;<br>- `-run DemoData` 9/9;<br>- `go test ./...` all ok;<br>- `demo-api.ps1 -Check` (read first; exits before any connection).<br><br>New risk 1 (Medium): the documented Admin email `admin@demo.temantumbuh.local` (`local-development.md`) plus the default name "Admin TemanTumbuh" violate the `VerifyDemoData` check "demo account name without (Demo)", so the first real run would roll back (fail-closed).<br><br>Low:<br>- risk 2: `EqualFold` accepts U+017F `ſ`, so a deliberately prepared junction bypasses the gate;<br>- risk 3: "shell not changed" holds only with `powershell -File`;<br>- risk 4: reruns fail after QA edits (generalises L-05);<br>- risk 5: TOCTOU window and similar.<br><br>L-05/L-10 can be deferred under conditions C1–C5 (seed twice back to back, never rerun after QA, reset all three stores, no Midtrans keys). |
| 2026-11-25 | main session | Spot-check of risk 1 | Confirmed: `demodata.go:1337-1338` (`users WHERE email LIKE <demo domain> AND name NOT LIKE '%(Demo)'`), `seedcmd.go:315` default name "Admin TemanTumbuh", and `seed-admin.ps1` has no name parameter. The email was introduced by the main session in `local-development.md`, and the same email appeared in the first audit's §12. Not fixed; waiting for the human |
| 2026-11-25 | main session | Documentation-only correction (human-approved) in `docs/setup/local-development.md`, "Demo environment" section only | Changes:<br>- demo Admin email changed to `admin@temantumbuh.local` (outside `@demo.temantumbuh.local`, so the "(Demo)" name check does not apply);<br>- rule "always `powershell -File`", with the reason;<br>- steps rewritten as 8 separate blocks (prepare, create database, migrate + reference, Admin, demo-data, idempotency rerun, check + start API, verify), each with working directory, expected output (taken from `seedcmd.go` messages), stop conditions, and no chaining;<br>- password snippets zero-free the BSTR and print nothing;<br>- reset note: recreate all three stores.<br><br>Checks run:<br>- diff against the saved copy: changes only inside the demo section, +142/−27 lines;<br>- no `admin@demo…` left in docs or scripts outside the two QA reports (history);<br>- `demo-api.ps1` appears only with `powershell -File`;<br>- `seed-admin.ps1` parameters and seed subcommands/flags match the code.<br><br>Nothing run: no database, migration, seeder or demo API. |
| 2026-11-25 | main session | Final documentation review and correction (human-requested), `docs/setup/local-development.md` only | Audit: no Git repository (`git status` exits 128, protocol §11), so changes were tracked by timestamp and file copies. Since the re-review report (18:29:16) only this doc and this task file changed. The previous round's edit to this file (the row above) was not listed as a changed file in that report; it is recorded here.<br><br>Corrections:<br>- **Step 2:** "created" (new) and "already exists" (unknown history) are separated.<br>- **Step 3:** a classification table by `state=`/`existing data=` from `migrate_status.go`/`migrate_gate.go`:<br>&nbsp;&nbsp;- NEW+EMPTY: apply;<br>&nbsp;&nbsp;- MANAGED: stop;<br>&nbsp;&nbsp;- MANAGED_PENDING (HAS_DATA): plan refuses, stop, no `-confirm-existing-data` without backup and approval;<br>&nbsp;&nbsp;- MISMATCH/FOREIGN/UNKNOWN: stop;<br>&nbsp;&nbsp;- undeterminable: stop with read-only checks only.<br>- **Step 4:** expected preflight updated.<br>- **Passwords:** an accurate explanation (plaintext in `SEED_PASSWORD` until removed, readable by the same user's processes, `ZeroFreeBSTR` wipes only the unmanaged copy). Step 6 always runs the cleanup and checks `SEED_PASSWORD still set: False`.<br>- **Step 8:** the 8080 check now distinguishes PASS (401 `INVALID_CREDENTIALS`, `users.go:164`), NOT VERIFIED (unreachable or other status, e.g. 429) and FAIL (accepted: stop).<br><br>Checks: all 13 PowerShell blocks parse (`Parser::ParseInput`, nothing executed). Nothing run: no database, migration, seeder or API. |
| 2026-11-25 | main session | Final pre-execution review (human-requested); `docs/setup/local-development.md` only, +9/−7 lines | Every step 1–8 command checked against `seedcmd.go`, `migrate_status.go`, `migrate_gate.go`, `config.go`, `users.go`, `demo-api.ps1`, `seed-admin.ps1`.<br><br>Four documentation errors fixed:<br>1. Step 3 let an existing database (step 2 "already exists") that looked `NEW`+`EMPTY` continue to apply. Now only `created` + `NEW`+`EMPTY` continues; every existing database stops for a read-only check.<br>2. Step 3 `MANAGED_PENDING`: the plan output was stated only as a refusal. With `EMPTY` it would exit 0 "would apply"; the row now says stop in both cases. This cannot occur while only `0001_init` exists.<br>3. Step 5: a stop left the plaintext `SEED_PASSWORD` in the environment. The cleanup line is now required on any stop. The MongoDB-after-commit failure (`error: PostgreSQL demo data committed, MongoDB failed …`, exit 1, `seedcmd.go:916`) gets one exact recovery: rerun only the `go run` line once.<br>4. "Known limitations" said to recreate only "the demo database"; it now says all three stores, each deletion or recreation with its own approval. The step 6 reset note gives no delete command.<br><br>Parser: 13/13 blocks parse; this proves only syntax, not operational correctness. Nothing run. |

## Escalation
- Child profiles and per-child progress need TT-007 (schema change); waiting for the human. Not built.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-25 | main session | Created, IN_PROGRESS |
