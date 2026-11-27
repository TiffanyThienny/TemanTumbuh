# TT-022: Product decisions implementation and remaining TT-021 issues

- **Status:** DONE
- **Assigned:** main session / `tt-backend`, `tt-web`, `tt-android`; verification `tt-qa-runner`, `tt-reviewer`
- **Created:** 2026-11-23

## Objective
Apply the product decisions the human approved after TT-021 (bottom-nav label "Toko", safe launch of the Snap checkout URL, Indonesian terms "Pencairan" / "Pengembalian Dana"). Handle Terms & Privacy honestly, and act on the two backend findings (payout/refund pagination, `suspended_reason`) after checking the actual code. No redesign; Warm Nature unchanged.

## Phase 1 audit (main session, 2026-11-23, code read)
| ID | Finding | Still valid? | Evidence | Action |
|---|---|---|---|---|
| D-A (TA-13) | Bottom-nav label "Marketplace" too wide at 320 dp | Yes | `android/.../ui/AppNavHost.kt:56` `TopItem(Routes.MARKETPLACE, "Marketplace", …)`; TT-021 interim ellipsis in `Overlays.kt` | Label "Toko" (nav item only; route, screen title, API/domain names unchanged) |
| D-B (TA-14) | `openSnap` fallback `startActivity` crashes when no app handles the URL | Yes | `ui/commerce/CommerceScreens.kt:51-59`: the `catch` calls `context.startActivity(...)` unguarded; `ui/common/ExternalIntents.kt` `startActivitySafely` already exists | Guard the fallback, return the result, show `NO_APP_FOR_LINK`-style feedback; URL, order, refresh-status flow unchanged |
| D-C (TW-23) | "Payout"/"Refund" in Admin vs "Pencairan" in Teacher | Yes | `web/src/app/admin/transactions/page.tsx` (tabs :436-437, toasts :214/:234/:275/:363, dialogs, empty states, captions), `admin/transactions/orders/[id]/page.tsx:95`, `admin/consultations/page.tsx:229`; Teacher `earnings/page.tsx:89` already "Pencairan" | UI copy only: "Pencairan", "Pengembalian Dana"; identifiers, endpoints, fields unchanged |
| D-D (TW-20) | Terms & Privacy: checkbox mentions documents that do not exist | Yes, and broader | See "Terms & Privacy audit" below | BLOCKED: needs product/legal input; no link, no invented text |
| B-A | Payout/refund lists not paginated | Yes | `backend/internal/app/finance.go:117-124` (`adminRefunds`), `:304-319` (`teacherPayouts`, `adminPayouts`) call `httpx.OK` with the full array (`ORDER BY created_at DESC`, no LIMIT). `docs/api/api.md:27` documents them as plain arrays, against the list convention at `:33` and `:56` (`meta`, `page`, `page_size` default 20 max 100). The web already sends `page`/`page_size` and uses `ListPager`/`isPaged` (`admin/transactions/page.tsx:148,263`, `teacher/earnings/page.tsx:45`). Android does not use these endpoints | Apply the existing list convention (contract first): `httpx.ParsePage` + `httpx.List`, filters unchanged |
| B-B (TW-22) | `suspended_reason` not in contract/types/UI | Yes | Returned at `backend/internal/app/admin.go:159-165` as a top-level key (`*string`, null when never suspended; cleared to NULL on activate at `:223`); `docs/api/api.md:263` says only "user + teacher profile + counts"; `web/src/lib/api/types.ts:393-397` `AdminUserDetail` has no field; `admin/users/[id]/page.tsx` does not show it | Document in the contract (no backend code change), add a backend test, sync the web type, show it on Admin user detail |

### Terms & Privacy audit
- **Web:** `web/src/app/(auth)/register/register-form.tsx:221-228`. A required checkbox "Saya menyetujui syarat dan ketentuan serta kebijakan privasi TemanTumbuh." with no link.
- **Android:** `ui/auth/AuthScreens.kt:194` has the checkbox "Saya menyetujui Syarat & Ketentuan dan Kebijakan Privasi", also with no link. `ui/account/AccountScreens.kt:385-386` has a card titled "Kebijakan Privasi" that holds a two-sentence informal statement, not a policy.
- **Backend:** no terms or consent field in the register request (`grep terms backend/internal/app/*.go` finds nothing). Consent is therefore a client-side check only and is not recorded server-side.
- **Repository:** no legal documents. A file and text search for terms/privacy/syarat/kebijakan found only `docs/design/screens.md:21,104` (UI spec) and the go-live checklist `docs/setup/midtrans-sandbox.md:72` "[ ] Legal: terms, refund policy, and privacy policy published".
- **Result:** BLOCKED / NEEDS PRODUCT-LEGAL INPUT. No change to the checkbox, the registration mechanism or the consent mechanism. Needs:
  - (1) Official Terms of Service, Privacy Policy and refund policy written or approved by the product owner or legal.
  - (2) A decision on where they are hosted (web route or external URL) and on the in-app links from Android and the web.
  - (3) A decision on whether consent must be recorded server-side (version + timestamp). This is a contract and schema change.
  - (4) Review of the informal Android "Kebijakan Privasi" card text against the real policy.

### Visual verification prerequisites (checked 2026-11-23)
- **Android:**
  - `.tools/android-sdk` has `platform-tools`, `platforms`, `build-tools` and `cmdline-tools`, but no `emulator` and no system image.
  - There is no AVD in `%USERPROFILE%\.android\avd`.
  - `adb devices` lists no device.
  - Result: not possible without downloading an emulator and an image (new tooling, needs approval) or connecting a device (needs approval).
- **Web (authenticated):**
  - A local stack is listening: API :8080 (pid 14652, the old binary; its replacement is still pending approval from TT-019), PostgreSQL :5432 (local `temantumbuh_utf8`), Redis :6379 and Mongo :27017.
  - It is a local development database, not production. Whether it holds only throwaway data has not been confirmed, and no test account or credentials were provided (`SEED_PASSWORD` is not set).
  - Creating an account or seeding would change that database. That was earlier forbidden without new approval ("Jangan mengakses atau memodifikasi database lokal hanya untuk mendapatkan screenshot tanpa persetujuan baru").
  - The running old binary would also not serve the new pagination.
  - Result: not done, needs the human (see Escalation).

## Scope
- **In:**
  - Android `ui/**` for D-A and D-B, plus UI tests.
  - Web UI copy for D-C, the `suspended_reason` type and UI (B-B), and pagination UI behaviour (B-A), plus tests.
  - Backend pagination of three list handlers and tests.
  - The `docs/api/api.md` contract.
  - Documentation.
- **Out:**
  - Auth and authorization.
  - The payment, Midtrans and checkout flow (other than the crash guard).
  - Entitlement, pricing and subscription rules.
  - The suspend policy and moderation.
  - AI simulation and the camera.
  - Database schema and migrations (none needed).
  - Dependencies, Gradle, SDK and manifest.
  - Production config and env files.
  - Replacing or restarting the running API binary, seeds, and changes to the local DB.
  - Legal text.

**Contract-change approval:** the human approved this in the TT-022 request, section 3A/3B ("Jika memang belum konsisten: buat atau perbarui API contract terlebih dahulu … implementasikan perubahan backend dan frontend sesuai contract"). The change applies the existing list convention (`api.md` :33/:56) and adds no new technical decision, so no new ADR is needed. It is additive: `data` stays an array and `meta` is added. A client that sends no `page` gets page 1 with 20 items. Today the only client is the web, which already sends `page`/`page_size` and handles `meta`.

## Files allowed to modify
- **`tt-backend`:**
  - `backend/internal/app/finance.go`: only `adminRefunds`, `teacherPayouts`, `adminPayouts` and, if needed, new paged query helpers. `queryRefunds`/`queryPayouts` keep their current callers' behaviour.
  - New test file `backend/internal/app/finance_pagination_test.go`.
  - New test file `backend/internal/app/admin_user_detail_test.go`.
  - `docs/api/api.md`: lines 27, 239, 263, 289, 292 and the surrounding rows only.
  - Follow-up D-C2 (added 2026-11-23 after the web grep): only the user-visible Indonesian `message`, `Title` and `Body` strings that say "Refund"/"payout" in `backend/internal/app/finance.go` and `commerce.go`. These are shown in Admin web toasts and notifications. Error codes, notification `Type`, dedupe keys, audit actions, JSON fields and SQL stay unchanged. Also tests that assert those strings.
- **`tt-web`:**
  - `web/src/app/admin/transactions/**`, `web/src/app/admin/consultations/page.tsx`, `web/src/app/admin/users/[id]/**`, `web/src/app/teacher/earnings/**`, `web/src/app/admin/dashboard/**` (copy only, if it says Payout/Refund).
  - `web/src/lib/api/types.ts` (`AdminUserDetail` only).
  - `web/src/lib/status.ts` (labels only).
  - `web/src/components/**` (copy only, where they say Payout/Refund), plus `web/src/components/ui/pagination.tsx` for the B-A pagination behaviour (doc comment, `outOfRangePage`, `usePageRecovery`; wording clarified 2026-11-24 after QA O-1).
  - New or updated UI tests.
- **`tt-android`:**
  - `android/app/src/main/java/id/temantumbuh/app/ui/AppNavHost.kt` (nav label only).
  - `ui/components/Overlays.kt` (only if needed).
  - `ui/commerce/CommerceScreens.kt` (`openSnap` and its call sites' feedback).
  - `ui/commerce/CommerceViewModels.kt` (only to surface a UI message, no flow change).
  - `ui/common/ExternalIntents.kt`.
  - New or updated tests under `android/app/src/test/java/**` (not contract fixtures).
- **main session:** this file, the board row, `docs/ui-ux/UI_REDESIGN_REPORT.md`, `docs/ui-ux/UI_QA_TT-021.md` (status of the Needs).

## Files NOT allowed to modify
- `backend/migrations/**`, `backend/internal/{auth,payment,platform,httpx}/**`, every other backend handler.
- `docs/database/**`, `docs/design/tokens.md`, `e2e/**`.
- Contract fixtures.
- `web/src/app/api/**`, `web/src/lib/{bff,auth,validation}/**`, `web/src/proxy.ts`.
- Android `data/**`, `domain/**`, `AppContainer.kt`, `MainActivity.kt`, the manifest and Gradle.
- Dependency files and env files.
- `.kiro/**`.

## Dependencies
TT-021 (DONE). TT-019 is IN_PROGRESS: the running API binary replacement is pending approval. The new pagination is therefore code and tests only, and the running stack is not updated.

## Acceptance criteria
- [x] Android bottom-nav label is "Toko", with the icon, route and navigation unchanged and readable at 320 dp and at large font. Test.
- [x] `openSnap` cannot crash when no app can open the URL. The user gets clear feedback. The URL, the order and the refresh-status flow are unchanged. Test for the no-handler case.
- [x] "Pencairan" / "Pengembalian Dana" are used consistently in the Teacher and Admin UI (nav, titles, headings, buttons, statuses, filters, tabs, empty states, toasts, errors, dialogs, labels), with no identifier, endpoint or field renamed. grep evidence.
- [x] Terms & Privacy audited and recorded as BLOCKED / NEEDS PRODUCT-LEGAL INPUT, with no invented link or text.
- [x] The contract (`docs/api/api.md`) is updated before code. `GET /admin/refunds`, `GET /admin/payouts` and `GET /teacher/payouts` return `meta` and honour `page`/`page_size`, with filters and ownership unchanged. Backend tests cover meta, page boundaries, filter and total, the out-of-range page and teacher scoping.
- [x] `suspended_reason` is documented (string or null), backend-tested (set on suspend, null after activate), in the web type and shown on Admin user detail, with an honest state when absent.
- [x] Web lint, typecheck, test and build pass. Android `testDebugUnitTest` and `assembleDebug` pass; `lintDebug` is run if possible offline, otherwise NOT RUN with the cause. Backend `go vet` and `go test ./... -count=1` pass.
- [x] Scope check: no protected path changed.
- [x] Visual verification is done only if the prerequisites are met; otherwise the blockers are documented. No claim of visual verification without evidence.
- [x] Independent QA (`docs/qa/2026-11-24-TT-022.md`) and review (`docs/reviews/2026-11-24-TT-022.md`; dated on the actual work day) are done. Docs and the board are updated.

## Test requirements
- **Backend** (`backend/`): `go vet ./...`; `go test ./... -count=1` (embedded PG on 55432; use `$env:TT_TEST_PG_CACHE` if set).
- **Web** (`web/`): `npm run lint`; `npm run typecheck`; `npm test`; `$env:API_BASE_URL="http://127.0.0.1:9"; npm run build`.
- **Android** (`android/`): `$env:JAVA_HOME="..\.tools\jdk17"; $env:ANDROID_HOME="..\.tools\android-sdk"; .\gradlew.bat cleanTestDebugUnitTest testDebugUnitTest assembleDebug --offline --console=plain`.

## Review required
Yes. Review is mandatory because the task touches the API contract and the checkout code path (crash guard), and changes UI copy.

## Known risks
- Pagination changes the default from "all" to 20 items for clients that send no `page`. The only client is the web, and it sends `page`.
- The running stack keeps serving the old shape until the API binary is replaced (pending approval). The web handles both shapes: `isPaged` shows "Menampilkan semua N" when there is no `meta`.
- No visual verification of authenticated pages or Android screens (prerequisites missing).

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-23 | tt-android | D-A: `AppNavHost.kt:57` label "Toko" plus `bottomNavLabels()` for tests; icon, route, screen title and Home tile unchanged; `Overlays.kt` ellipsis fallback kept. D-B: `launchCheckout` (pure; Custom Tabs, then `startActivitySafely` fallback; never throws) returns `CheckoutLaunch {SKIPPED, OPENED, NO_APP}`. `openSnap` delegates to it. All 3 call sites give feedback through `NO_APP_FOR_CHECKOUT` (no order-status claim). `OrderStatusState.checkoutNotice` is kept apart from `message`, so the ON_RESUME refresh does not hide it; `CheckoutLaunchNotices` is an in-memory one-shot hand-off. New `PolishTT022Test.kt` (10 tests). Reported: 133 tests, 0 failures; assembleDebug ok; lintDebug NOT RUN (offline) | Read `launchCheckout`/`openSnap`/`CheckoutLaunchNotices` and the call sites. `canOpenCheckout` guard, `redirectUrl`, Custom Tabs first and the navigation order are unchanged. `find -newer` on the task file: only `AppNavHost.kt`, `CommerceScreens.kt`, `CommerceViewModels.kt`, `ExternalIntents.kt` in `main` |
| 2026-11-23 | tt-web | D-C: "Pengembalian Dana"/"Pencairan" in admin transactions (tabs, captions, filters, dialogs, toasts, empty states, simulation notice, create dialog), order detail card, admin consultations; Teacher earnings was already "Pencairan". B-B: `AdminUserDetail.suspended_reason?: string \| null`; suspended users get a warning Banner "Akun ini dinonaktifkan." with "Alasan penonaktifan: …" or "Alasan tidak tercatat.", plain text. B-A: `isPaged` comment updated; `outOfRangePage` + `usePageRecovery` on admin refunds, admin payouts and teacher payouts. Tests: new `transactions-page.test.tsx` (10), +3 admin, +2 teacher, pagination unit. Reported: lint 0, typecheck 0, 23 files 182/182, build ok | `find -newer`: 11 files, all inside the claim (`lib/api/types.ts` only `AdminUserDetail`). Read `outOfRangePage` (moves only backwards, so no loop) and the user-detail reason line. Main-session grep found backend message strings in English → follow-up D-C2 |
| 2026-11-23 | tt-backend | B-A/B-B contract first (`api.md` :27/:28 note, :240, :264, :290, :293; payout item fields corrected to the actual code). `finance.go`: `adminRefunds` and new `pagedPayouts` (teacher, admin) with `ParsePage`, a count using the same WHERE, `LIMIT/OFFSET`, `httpx.List`, order `created_at DESC, id DESC`. Single-item/order-detail callers unchanged except the tiebreak. New `finance_pagination_test.go` (3 tests) and `admin_user_detail_test.go` (1). Reported: `go vet` clean; `go test ./... -count=1` ok | `find -newer` on `backend/`, `docs/api`, `docs/database`: only `finance.go`, the 2 new tests and `api.md`. Read `adminRefunds` and `pagedPayouts`. The running API (old binary) is not rebuilt (needs approval) |
| 2026-11-23/24 | tt-backend (D-C2), main session | D-C2: user-visible Indonesian strings in `finance.go` (:64, :71, :164, :170, :182-186, :433-467) and `commerce.go` (:676-677) now say "pengembalian dana"/"pencairan". The agent changed the files (22:54) but its handoff was lost in the session restart; the main session verified directly | Grep over all of `backend/internal` and `cmd` (non-test): no human-readable English refund/payout left. Error codes, notification `Type`/`Category`, dedupe keys, audit actions/targets, JSON tags and SQL unchanged (read lines). Main session re-ran everything on 2026-11-24: backend `go vet ./...` exit 0, `go test ./... -count=1 -v` exit 0 (5 packages ok, `internal/app` 409 s, 87 top-level tests + 15 subtests PASS, 0 FAIL, 0 SKIP; the 4 new TT-022 tests PASS); web lint 0, typecheck 0, 23 files 182/182, build ok; Android BUILD SUCCESSFUL, 19 suites, 133 tests, 0 failures, 0 errors (assembleDebug up to date, APK 22:45 built after the last Android source change) |
| 2026-11-24 | QA + review + main-session follow-up | QA `docs/qa/2026-11-24-TT-022.md`: PASS (backend vet 0, `go test ./...` 87 top-level + 15 subtests, 0 FAIL; web 182/182, build ok; Android 133 tests, 0 failures; scope, greps, payment flow and contract-vs-code checks clean; O-1 and O-3 claim wording fixed in this file). Review `docs/reviews/2026-11-24-TT-022.md`: APPROVED WITH NOTES (no Critical/High/Medium). Main session fixed L-1 (`finance.go:390` "Simulasi pencairan: …", `commerce.go:689` "Pengembalian dana tercatat dari Midtrans"; existing stored rows keep the old text, and no data migration was done), L-2 (`commerce.go:677` "Komisi guru untuk pesanan ini sudah dicairkan sebelum dana dikembalikan; perlu penyesuaian manual."), L-3 (`usePageRecovery` takes `error` and reports no recovery after a failed fetch; 3 calls updated; +3 `renderHook` tests) and L-4 (`t.Cleanup` deletes the future-dated payouts, refunds and orders). L-5 (pre-existing: `admin.go:160` ignored error, unbounded `page` in `httpx.ParsePage`, `api.md:239` earnings transactions documented as a plain array) and L-6 (label-width heuristic, not rendered) are recorded for follow-up | Re-ran: backend `go vet` 0, `go test ./... -count=1 -v -timeout 30m` exit 0 (5 packages ok, 87 top-level + 15 subtests PASS, 0 FAIL, 0 SKIP; TT-022 tests PASS); web lint 0, typecheck 0, 23 files 185/185, build ok. Files changed after the review: only `finance.go`, `commerce.go`, `finance_pagination_test.go`, `admin/transactions/page.tsx`, `teacher/earnings/page.tsx`, `pagination.tsx` and its test (all inside the claim). Android untouched after QA. These follow-up fixes were verified by the main session, not by a second independent run |

## Escalation
Open for the human (not blocking the TT-022 acceptance criteria, which require these to be recorded honestly):
1. **Terms & Privacy:** official documents, hosting, link placement and server-side consent recording (product/legal).
2. **Visual verification:** choose one of:
   - (a) approve downloading the Android emulator and a system image into `.tools/`;
   - (b) connect a device and approve installing the debug APK;
   - (c) for the web, provide a test account on a database confirmed to be throwaway, or approve creating one in a separate `temantumbuh_demo` database with `seed demo` (ADR 0015) and running a second API instance against it.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-23 | main session | Created after the Phase 1 audit; status IN_PROGRESS |
| 2026-11-24 | main session | All implementation returned and verified; full re-run green; status IN_REVIEW (QA, review next) |
| 2026-11-24 | main session | QA PASS; review APPROVED WITH NOTES; L-1..L-4 fixed and re-verified; L-5/L-6 recorded. All acceptance criteria checked; Terms & Privacy BLOCKED (product/legal), visual verification NOT VERIFIED (prerequisites missing), running API not rebuilt (approval). Status DONE |
