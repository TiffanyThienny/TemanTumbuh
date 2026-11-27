# TT-021: UI/UX quality assurance and final polish (after TT-020)

- **Status:** DONE
- **Assigned:** main session / `tt-web`, `tt-android`; verification `tt-qa-runner`, `tt-reviewer`
- **Created:** 2026-11-23

## Objective
Audit the Warm Nature UI delivered in TT-020 across the Android Parent app, the Teacher web and the Admin web for consistency, responsiveness, accessibility, interaction and content, then fix the proven in-scope problems (Critical and High first; Medium when low-risk and clear) without redesigning or changing behaviour.

## Scope
In: presentation code and UI tests on both platforms, UI/UX documentation. Audit of every page and shared component against `docs/design/design-system.md`, `tokens.md`, `screens.md` and ADR 0016.
Out (unchanged from TT-020): `backend/`, database, migrations, seeds, API contract, auth/authorization, payment/Midtrans/checkout flow, entitlement/pricing/subscription rules, validation rules, AI simulation behaviour and camera (CameraX Preview only; no ML), dependencies, Gradle/SDK/manifest, production config, env files. Anything that needs those is recorded as a Need, not implemented. No fake data. Product decisions or risky changes stop for human approval.

Verification method (human decision carried over from TT-020, 2026-11-21): static only. Web public pages via CDP screenshots against a dev server with a dead `API_BASE_URL`; no login against the local stack, no backend contact, no device/emulator, no install. New visual-verification options are proposed to the human, never assumed.

## Files allowed to modify
- main session: this file, board row, `docs/ui-ux/**` (new `UI_QA_TT-021.md`, report/audit updates, screenshots), `docs/design/{design-system,screens}.md` (documentation alignment only; token values unchanged — `tokens.md` is a protected contract).
- `tt-web`: `web/src/**` UI code, styles, components, pages, UI tests. Not: `web/src/app/api/**`, `web/src/lib/{bff,auth,api,validation}/**`, `web/src/proxy.ts`, `web/package*.json`, `next.config.*`, env files.
- `tt-android`: `android/app/src/main/java/id/temantumbuh/app/ui/**`, `android/app/src/main/res/**` (not `xml/network_security_config.xml`), UI tests under `android/app/src/test/**` (not contract fixtures). Not: `data/**`, `domain/**`, `AppContainer.kt`, `MainActivity.kt`, manifest, Gradle, SDK levels, dependencies.

## Files NOT allowed to modify
`backend/**`, `docs/api/**`, `docs/database/**`, `docs/design/tokens.md`, `e2e/**`, contract fixtures, `.kiro/**`, dependency files.

## Dependencies
TT-020 (DONE). ADR 0016.

## Expected output
Audit table (ID, platform, page/component, finding, severity, evidence, recommendation) per platform; fixes for proven Critical/High and low-risk Medium findings with tests; QA and review reports; `docs/ui-ux/UI_QA_TT-021.md`.

## Acceptance criteria
- [x] Every Android Parent screen and every Teacher/Admin web page and shared component audited; findings recorded with severity and evidence (no preference-only findings).
- [x] All in-scope Critical and High findings fixed; Medium fixed where low-risk and clear, otherwise recorded.
- [x] No regression of TT-020 fixes (W-1..W-6, A-1..A-4, N-1..N-3) — tests still pass.
- [x] Warm Nature tokens and shared components used consistently (grep: no hard-coded colours outside theme files).
- [x] Responsive (web 320/360/375/390/414/768/1024/1280/1440; Android widths, font scale, IME, insets) and accessibility checked in code; visual verification limits stated honestly.
- [x] No change to business logic, API contract, auth, payment, entitlement, validation rules, AI simulation or camera (diff/mtime-checked).
- [x] Web `npm run lint`, `typecheck`, `test`, `build` and Android `testDebugUnitTest`, `assembleDebug` pass; `lintDebug` run only if possible offline, otherwise reported NOT RUN with cause.
- [x] Docs, work log and board updated.

## Test requirements
Web (`web/`): `npm run lint`, `npm run typecheck`, `npm test`, `$env:API_BASE_URL="http://127.0.0.1:9"; npm run build`.
Android (`android/`, PowerShell): `$env:JAVA_HOME="..\.tools\jdk17"; $env:ANDROID_HOME="..\.tools\android-sdk"; .\gradlew.bat cleanTestDebugUnitTest testDebugUnitTest assembleDebug --offline --console=plain`.

## Review required
Yes (UI changes: accessibility and design consistency).

## Known risks
- No visual verification of authenticated pages or Android screens (human decision).
- Polish changes can regress behaviour; only existing and new unit tests catch it.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-23 | tt-web | Audit of every Teacher/Admin/auth page, shell and shared component: 28 findings (TW-01..TW-28), 0 Critical, 0 High, 9 Medium (all fixed), 19 Low (9 fixed, 10 recorded). Fixes: per-page document titles (26 segment layouts + area templates, WCAG 2.4.2), schedule gridcell nesting and duplicate-rule click, Tabs + new `TabPanel` (10 pages), focus to first invalid field in FormDialog/ServiceDialog, booking sub-form focus, admin detail grid `minmax(0,1fr)`, Indonesian user-summary labels, admin order date-range check, toast list semantics, sidebar `aria-pressed`, nested card shadow (earnings), new-tab hints, file-name title, heading levels, empty-state descriptions, register terms `*`. Reported: lint 0, typecheck 0, 161/161 tests (from 138), build ok | Protected web paths, `backend/`, `docs/api/` not newer than the task file (find -newer). Read `admin/layout.tsx` title template and one segment layout. Main session: design-system.md §6 conventions (page titles, Tabs/TabPanel, dialog form focus); screenshot tool +375/414; `/login`, `/register` at 11 sizes in `docs/ui-ux/screenshots/tt-021/web/` (22 entries, 0 overflow/console/failed/HTTP errors; dev server port 3100 dead API, stopped, port free) |
| 2026-11-23 | tt-android | Audit of every Parent screen and shared component: 20 findings (TA-01..TA-20), 0 Critical, 3 High (TA-02 title+badge rows squeeze titles at large font, TA-04 learning glyph breaks "10" into two lines at font 2.0, TA-05 audio controls clipped), all fixed; Medium TA-01/03/06/07/08/09/10/11/13 fixed (TA-13 interim ellipsis); Low TA-12 fixed, TA-14..20 recorded. New `TtTitleRow`, `LearningGlyph`, `startActivitySafely`; Home no longer claims "Belum berlangganan" when the request failed; simulation "Selesai" one-shot; notification-pref saves serialised; stale dialog error cleared; camera box max width (layout only). Reported: 123 tests, 0 failures, assembleDebug ok | Only `ui/**` and the new test changed (find -newer); read `SimulationViewModel.finish` guard. Decisions raised: bottom-nav label "Marketplace" too wide at 320dp (TA-13); `openSnap` fallback guard is in the checkout flow (TA-14, left untouched) |
| 2026-11-23 | QA + review + tt-web follow-up | QA `docs/qa/2026-11-23-TT-021.md` PASS (web 161/161, Android 123/0 failures, scope clean, TT-020 regressions pass, screenshots 22/22 clean; lintDebug NOT RUN offline). Review `docs/reviews/2026-11-23-TT-021.md` APPROVED WITH NOTES (M-1 nested titles, M-2 audit doc, L-1..L-5). tt-web fixed M-1 (parent layouts `{default, template}`, resolved-title test), L-1 (partial-hour "Sebagian" state, rule unchanged), L-2 (chips hidden for invalid range), L-4 (error toasts persist). Main session wrote `docs/ui-ux/UI_QA_TT-021.md` (M-2) | Re-ran `npm run lint` 0, `typecheck` 0, `npm test` 22 files 165/165; protected web paths unchanged since the review (only `.next` build output newer). L-3 (TA-14 openSnap guard) and L-5 (TA-13 nav label) left for the human |

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-23 | main session | Created |
| 2026-11-23 | main session | Audit (48 findings: web 28, Android 20; 0 Critical, 3 High fixed), fixes, QA PASS, review APPROVED WITH NOTES, review notes M-1/M-2/L-1/L-2/L-4 fixed; `docs/ui-ux/UI_QA_TT-021.md`; design-system §6 conventions; screenshots `docs/ui-ux/screenshots/tt-021/web/`. All acceptance criteria checked (visual verification limited by the human-decided static method). Status DONE |
