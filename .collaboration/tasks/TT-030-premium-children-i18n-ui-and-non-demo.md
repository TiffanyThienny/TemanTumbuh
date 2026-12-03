# TT-030: Premium child profiles, Indonesian/English, compact learning UI, owned-filtered store, non-demo build

- **Status:** IN_PROGRESS
- **Assigned:** main session / `tt-backend`, `tt-android`, `tt-reviewer`
- **Created:** 2026-12-01

## Objective
Make the Parent app usable on a phone without demo mode against the demo API, with:
- one free child profile and further profiles for Premium subscribers, enforced by the backend;
- a complete Indonesian/English UI;
- compact Belajar, learning activity and history screens;
- a store that hides materials the Parent already owns.

The human titled the request "TT-029". That ID was already used, so this is TT-030.

## Decisions (human, 2026-12-01)
- **Premium child rule.** Approved, with the backend implementation of the TT-007 child-profile target (migration plus API). Recorded in ADR 0018.
- **Premium ends.** Profiles are kept. The oldest stays usable; the others are locked (readable and deletable, not editable or usable for new sessions). No new profile beyond the first.
- **Number 6.** The demo data changes to "Enam pisang" through the Admin API (`PATCH /admin/learning/contents/{id}`) on the demo database only. Number 10 stays "Sepuluh pisang". This supersedes the earlier choice "tetap 6 bintang" made the same morning. Seeds and the primary database are unchanged.
- **Environment.** The non-demo debug build uses the demo API `127.0.0.1:8081` through USB `adb reverse`. Real writes to `temantumbuh_demo` (orders, bookings, learning sessions, `PATCH /me`, child profiles) are approved. Nothing is deleted or reset. Port 8080 and the primary database are not used.
- **Midtrans Sandbox keys (human, 2026-12-01, follow-up request "Konfigurasi Midtrans Sandbox"):**
  - Approved order: (1) the review fix M-1 is done; (2) the main session runs `seed migrate` against `temantumbuh_demo` only; (3) the main session stops the running demo API; (4) the human starts `demo-api.ps1 -MidtransSandbox` and enters the keys.
  - Keys come in through the existing hidden prompt only, never a file.
  - No public tunnel: payment status is verified with the Get Status re-check (`refresh-status`, and the reconciliation worker only with `-Workers`). The webhook and its signature check stay in the code but Midtrans does not call them.
- **Earlier list (2026-12-01), now partly superseded by the approval above.** Not decided, and not done without approval:
  - restarting the demo API;
  - applying migration 0002 to `temantumbuh_demo`;
  - migrating the primary database;
  - Midtrans production.

## Audit (2026-12-01, main session)
- **Already done in TT-029** (IN_REVIEW; installed APK built 11-30 14:23 contains it):
  - the Midtrans Sandbox flow (backend unchanged: SHA512 signature, Status API re-check, amount match, deduplicated `payment_events`, monotonic status);
  - the Login/Register redesign;
  - drawings for 6–10;
  - "Belajar lagi".

  TT-030 only adds the language picker to Register and uses the existing `SUBSCRIPTION` order for Premium. It does not redo the rest.
- **Sandbox keys.** No `TT_DEMO_MIDTRANS_*` keys exist in any scope. The demo API started today without `-MidtransSandbox`, so checkout answers 503 `PAYMENT_NOT_CONFIGURED` until the human restarts it with keys.
- **Premium plan.** `GET /subscription-plans` on 8081 returns one plan: "Bulanan", 49000, 30 days, benefits "Akses semua materi langganan" and "Materi baru setiap minggu". No product decision previously tied children to Premium (TT-005, ADR 0010); ADR 0018 adds it.
- **Child profiles.** No backend (no migration after 0001, no endpoint). Android keeps them only in the debug demo Room store (TT-027).
- **Localization.**
  - Android has 3 entries in `res/values/strings.xml`, no `values-en`, and the UI text is hard-coded in Kotlin (about 16.5k lines).
  - The backend has `PATCH /me {language:"id"|"en"}`, and `User.language` exists. `POST /auth/register/parent` has no language field, so the app sends `PATCH /me` after register.
  - Learning contents are bilingual (`word_id/en`, `sentence_id/en`, `audio_text_id/en`).
  - Materials, teacher profiles, plan names and benefits, and notification texts come from the API in one language. They are reported, not translated.
- **Learning history.** `GET /learning/sessions` returns the Parent's own sessions with no filter parameters. Date-range, category, child and sort filtering are client-side.
- **Store.** `GET /me/library` returns owned materials with `source` PURCHASE or SUBSCRIPTION. The store filters by material id.
- **Reschedule and cancel.** These exist in the API (`/bookings/{id}/reschedule`, `/cancel`).

## Plan (slices, run one at a time)
- **B1 `tt-backend`: child profiles (ADR 0007 + ADR 0018).**
  - Migration `0002_child_profiles`;
  - `GET/POST /me/children`, `PATCH/DELETE /me/children/{id}`;
  - the limit check in the insert transaction with the user row `FOR UPDATE`;
  - computed `locked`;
  - `child_id` on `POST /learning/sessions` and in the session response, validated for owner and not locked;
  - deleting a child deletes its linked sessions and events (Q3);
  - `api.md` and `docs/database/*`;
  - tests.

  No change to the primary database, seeds, or running services.
- **A1 `tt-android`: function and layout.**
  - Belajar as a compact list with an expandable info row;
  - a compact learning activity screen;
  - Riwayat Belajar with a recent list plus "Lihat Semua", a full history screen, a date-range picker, compact category and child filters, and sort;
  - Toko hides owned materials (`/me/library` ids; subscription access counted when the material is `subscription_eligible` and the subscription is active);
  - the Premium offer screen with an illustration and the plan from `/subscription-plans`;
  - child profiles through the API in non-demo mode (the local store remains for demo mode);
  - learning sessions with `child_id`;
  - non-demo config (`temantumbuh.demoMode=false`).
- **A2 `tt-android`: localization.**
  - String resources `values` (id) and `values-en` for every UI text;
  - a language picker on Register and in Akun;
  - per-app locale persisted;
  - `PATCH /me` after register and on change; the server language is applied after login;
  - learning content and TTS follow the app language.
- **M1 main session.**
  - A script for the number-6 Admin `PATCH` (the human enters the Admin password; the token is never printed);
  - after approval: `seed migrate` on `temantumbuh_demo` and a demo API restart (the human starts it with `-MidtransSandbox`).
- **R1 `tt-reviewer`.** Mandatory: schema, migration, API contract, entitlement and payment-adjacent logic, UI.
- **Build** `assembleDebug` for the APK. No QA, regression or screenshot work (the human does manual QA).

## Files allowed to modify
- **B1:**
  - `backend/migrations/0002_child_profiles.{up,down}.sql` (new);
  - `backend/internal/app/children.go` (new) and `children_test.go` (new);
  - `backend/internal/app/server.go` (routes only);
  - `backend/internal/app/learning.go` and its test (`child_id`);
  - `backend/internal/learning/**` (session `child_id`, delete by child);
  - `backend/internal/app/harness_test.go` (only if a new store method needs the fake);
  - `docs/api/api.md`;
  - `docs/database/erd.md`, `docs/database/data-placement.md`;
  - test-only, added 2026-12-01 after B1 found 6 migration-gate tests hard-coded to `0001_init`: `backend/internal/app/migrate_lock_gate_test.go`, `migrate_status_test.go`, `seedcmd_test.go`.
- **A1, A2:** `android/app/src/{main,debug,release,test}/**`, `android/app/build.gradle.kts` (only if a dependency for per-app locales is needed), `android/local.properties`, `android/app/src/test/resources/contract/**` (new fixtures for `/me/children`).
- **Main session:** this file, the board row, `docs/adr/0018-*.md`, `docs/setup/local-development.md` (non-demo phone section), `docs/checklist.md`.

## Files NOT allowed to modify
`web/`, seeds (`backend/internal/seed/`, `backend/cmd/seed/`), migration 0001, `.claude/`, `.kiro/`, payment code (`backend/internal/payment/`, `commerce.go`), `docs/setup/scripts/demo-api.ps1`. Also: the primary database, port 8080, and any service stop or restart without approval.

## Acceptance criteria
- [ ] Without an active subscription, a second `POST /me/children` is refused by the backend (`402 CHILD_LIMIT_REACHED`). With one it succeeds. Parallel requests cannot exceed the limit. Owner checks hold on every route.
- [ ] After the subscription ends, the oldest profile is usable and the others are `locked` (no edit, no new session), and none is deleted.
- [ ] A session `child_id` is validated against the owner and the lock. Deleting a child removes its linked sessions and events.
- [ ] Add-child flow: with one profile and no subscription, the app opens the Premium offer (illustration, child benefit, the plan's own benefits, price and period from the API) instead of the form. Paying uses `POST /orders {type:SUBSCRIPTION}` → Snap → `refresh-status`, and the form opens only when the server shows an active subscription.
- [ ] Every UI text comes from string resources in Indonesian and English. The language is chosen on Register and in Akun, persisted, and applied after restart and login. Texts from the API that exist in only one language are listed in the report.
- [ ] The learning activity is compact: the illustration is the focus, progress is small, audio is easy to find, and nothing is hidden behind the bottom bar. Number 6 shows six bananas and the text matches (after the data change).
- [ ] Riwayat Belajar: no 7/30/Semua chips. It has a date range picker, compact category and child filters, a recent list with "Lihat Semua", and a full history screen with sort. Data comes from the server in non-demo mode.
- [ ] Belajar: a compact list (icon, name, count, chevron), with an expandable info that is closed by default.
- [ ] Toko hides materials the Parent owns (purchase or active subscription access, by id). Search, category and sort still work. After a verified purchase the material leaves the store and appears in Materi Saya.
- [ ] The non-demo debug build talks to `127.0.0.1:8081`. The remaining local or simulated features are listed honestly.
- [ ] `go vet`, the backend tests for the new code, and `assembleDebug` pass.

## Test requirements
- **Backend:** `go vet ./...`; `go test ./internal/app -run 'Child|Learning' -count=1`; `go test ./... -count=1`. The test harness uses its own embedded PostgreSQL on 55432 and does not touch the demo or primary database.
- **Android:** `powershell -File .tools\gw.ps1 assembleDebug compileDebugUnitTestKotlin`. Unit tests only for new pure logic; no regression run (the human's choice).

## Review required
Yes: schema, migration, API contract, a subscription-dependent rule, and UI.

## Known risks
- Localization touches almost every Android UI file. It runs last, after A1.
- Migration numbering: 0002 is taken here. TT-019's planned CP1 migration moves to the next number.
- The primary API cannot be restarted on the new code until the primary database is migrated (separate approval).

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-01 | `tt-backend` B1 | Migration `0002_child_profiles`, `children.go` (+test, 5 integration tests), 4 routes in `server.go`, `child_id` in `learning.go` and `internal/learning/store.go` (`DeleteByChild`, sparse index), `api.md`, `erd.md`, `data-placement.md`. Reported: vet 0; `-run 'Child|Learning'` PASS; full suite 6 FAIL, all migration-gate tests hard-coded to `0001_init` (outside the claim) → claim extended to 3 test files, fix running | Read the migration and the `children.go` structure: `FOR UPDATE` on the user row before the limit check (`children.go:261`), `locked` computed, `{data}` envelopes (`httpx.OK/Created`). Mongo implementation untested (in-memory store only) |
| 2026-12-01 | `tt-backend` B1 follow-up | Test-only: `migrate_status_test.go`, `migrate_lock_gate_test.go`, `seedcmd_test.go` take their expectations from the embedded versions, and the test-only versions moved to 9001+. Reported: `go vet ./...` 0; `go test ./... -count=1` exit 0 (app 559s, config, notify, payment, platform ok) | `git ls-files --eol`: `server.go`/`learning.go` were LF in the index and are LF now; `git diff --stat` shows only the intended +4 / +39 −2 lines |
| 2026-12-01 | `tt-reviewer` B1 | `docs/reviews/2026-12-01-TT-030-B1.md`: APPROVE WITH NITS. M-1 (Mongo `DeleteByChild` can orphan events on a partial failure), L-1 (`AddEvent` race), L-2 (index not really sparse), L-3 (no cap for subscribers: product decision, open for the human), L-4 (Mongo calls inside a PG tx without a timeout), L-5 (error-code naming, documented). Reported: vet 0, targeted tests pass | M-1, L-1, L-2 and L-4 sent back to `tt-backend`; L-3 noted for the human; L-5 accepted |
| 2026-12-01 | `tt-backend` review fixes | Changed `store.go`, `children.go`, `learning.go`, `children_test.go`, `data-placement.md`, `api.md`.<ul><li>**M-1:** Mongo/Memory `DeleteByChild` deletes events, then sessions, then sweeps events again.</li><li>**L-1:** `Event.child_id`; Mongo `AddEvent` requires an owned open session and re-checks after the insert.</li><li>**L-2:** partial index `parent_child_partial`, tolerant on conflict.</li><li>**L-4:** 5 s timeout for store calls inside PG transactions.</li><li>New tests: `TestChildDeleteRetryAfterPartialStoreFailure`, `TestChildDeleteLearningStoreTimeout`.</li></ul>Reported: vet 0; `-run 'Child|Learning'` 8/8 PASS; the full suite with the default timeout was killed at 11 min (no failure), and with `-timeout 30m` exit 0, 103 PASS in 533 s. The subagent stopped its own leftover test PostgreSQL on 55432 (its own temp folder) | Read `Mongo.DeleteByChild` (`store.go:267-298`): the order and the retry by `child_id` are correct. Not tested against real MongoDB (in-memory only). Behaviour change: Mongo `AddEvent` now returns 404 for a missing, ended or foreign session (documented). Note for CLAUDE.md: the full backend suite needs `-timeout 30m` on this machine |
| 2026-12-01 | main session (approved deploy steps) | Demo deploy of migration 0002:<ul><li>`seed migrate -plan` on `temantumbuh_demo`: MANAGED_PENDING, pending `[0002_child_profiles]`, HAS_DATA → would refuse (expected).</li><li>Backup with `pg_dump -Fc` (PostgreSQL 18 client) → `.tools\backups\temantumbuh_demo-before-0002-20261201-092643.dump` (121528 bytes, exit 0).</li><li>`seed migrate -expect-db temantumbuh_demo -expect-port 5432 -confirm-existing-data temantumbuh_demo` → `applied [0002_child_profiles]`, exit 0.</li><li>The demo API on 127.0.0.1:8081 (pid 25628, `go-build\…\api.exe`) was stopped; 8081 free.</li></ul>No listener on 8080 at the time. Primary database not touched | Command output read directly. The human starts `demo-api.ps1 -MidtransSandbox` next |
| 2026-12-01 | `tt-android` A2 (interrupted by an API rate limit, then resumed) | Localization:<ul><li>`values` 869 strings + 21 plurals, `values-en` 868 + 21; 889 translatable keys identical, with the same placeholders.</li><li>`UiText` for ViewModels; `AppLanguage` (DataStore as the source of truth; `LocaleManager` on API 33+, `attachBaseContext` on 26–32, no appcompat or gradle change); `locales_config.xml`.</li><li>Picker on Register (best-effort `PATCH /me`) and in Akun; `user.language` applied at login.</li><li>A session 404 is treated as "session ended".</li><li>The in-activity ID/EN switch is now a temporary override.</li></ul>Reported: `assembleDebug compileDebugUnitTestKotlin` and `compileReleaseKotlin` BUILD SUCCESSFUL; `LocalizationTT030Test` 7/7; the ui.* subset 209 tests with 2 FAIL in `ConsultationTT027Test` (they expect a simulated new demo booking; TT-029 sends new bookings to the server). The API and mock texts that stay single-language are listed in the handoff | APK `app-debug.apk` 13:49; no source file under `src/main` is newer. BuildConfig: `DEMO_MODE=false`, `API_BASE_URL=http://127.0.0.1:8081`. The two `ConsultationTT027Test` failures are open (they encode pre-TT-029 behaviour). Keep the temporary in-activity switch |
| 2026-12-01 | `tt-reviewer` Android | `docs/reviews/2026-12-01-TT-030-Android.md`: approve with follow-ups, no Critical or High. M-1 (tab state and child id survive logout: cross-account leak risk), M-2 (no reload after Premium becomes active), M-3 (form limits 30/80 vs server 40/60), plus 10 Low. Reported: 6 TT-030 test classes pass (43 tests) | M-1…M-3 and the small Lows (plural, TalkBack, server `estimated_age`, clearing the selected child) plus the 2 `ConsultationTT027Test` failures sent to `tt-android`. Accepted as documented limitations: server messages stay Indonesian, the 250-session cap, the fixture recapture, the language revert, the replacement-session child switch. For the human: record the English AI-label wording in CLAUDE.md |
| 2026-12-01 | `tt-android` review fixes | Fixes:<ul><li>M-1: `resetForAccountChange` (`popUpTo(0)` and `clearBackStack` for every tab) on login, register, logout, password change and expiry; `forgetAccountChoices` clears `selectedChildId`.</li><li>M-2: reload on resume (child form when locked or failed; Akun child section).</li><li>M-3: `NICKNAME_MAX` 40, `NEED_MAX_LENGTH` 60.</li><li>Lows L-3, L-6, L-7 (plurals), L-8 (TalkBack).</li><li>The 2 `ConsultationTT027Test` tests updated to the TT-029 behaviour.</li></ul>Reported: `assembleDebug compileDebugUnitTestKotlin` OK; 9 classes, 101 tests, 0 failures | Read `AppNavHost.kt:141-149` and checked the call sites (`:85-86`, `:165-166`). Main session added the English AI label and disclaimer to CLAUDE.md (L-10). Open: L-1 (the backend 503 text mentions MongoDB), L-2, L-4, L-5, L-9 |
| 2026-12-01 | `tt-android` A1 | Compact Belajar list and activity, Riwayat + full history, store hides owned items, children via API, Premium offer (`PremiumOffer.kt`), `child_id`, `local.properties` demoMode=false. Reported: `assembleDebug compileDebugUnitTestKotlin` BUILD SUCCESSFUL; 5 new test classes, 36/36 pass; APK 12-01 08:47 | Checked against B1: `/me/children` envelopes `{data}` match; `GET /learning/sessions` paging `page`/`page_size`/`meta.total` (`httpx.List`) matches `allSessions` (at most 5×50 = 250 sessions; note). The Premium offer takes the price and benefits only from `/subscription-plans`. `me_children.json` written from the contract (recapture after deploy). Not device-tested |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-01 | main session | Created from the human's request; audit; decisions recorded; ADR 0018 written; IN_PROGRESS |
| 2026-12-01 | main session | The human asked again that the phone build looks like the normal app: `demoMode=false`, API 8081 via `adb reverse`, no Demo Mode UI on real data, no placeholders where the API exists, no faked success. This is within the scope already approved here and in TT-031. A non-demo audit was added to the TT-031 Android slice (same files, one agent at a time). Services checked after the session restart: devstack 5432/6379, Mongo 27017 and the demo API 8081 (`midtrans: configured`, binary from before 0003) are running; phone not connected |
