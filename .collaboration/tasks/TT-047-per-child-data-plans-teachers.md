# TT-047: Per-child local data, plans UI, Account header, teacher accounts and materials

Status: IN_PROGRESS · Owner: main session (following tt-android and tt-backend rules) · Created 2026-12-10

## Objective
Human requests 2026-12-10:
1. "Benda Kesayanganku" and "Menggambar Ajaib" belong to each child; a new account (or another child) starts from zero.
2. Help & About shows no demo/simulation card.
3. "Langganan" and the add-child offer show the same plans the same way, with a nicer UI; the active plan is marked.
4. Better top of the Account page, naming the active plan.
5. Seven teacher accounts (given by the human), each with at least 5 different materials whose preview differs from the full material.

## Files changed
- Android: `ui/access/ChildGate.kt` (selected child id, `LocalActiveChildId`, memory cleared on logout), `ui/AppNavHost.kt`, `AppContainer.kt` (`appContext`), `data/myobjects/MyObjectStore.kt` + new `LocalChildKey.kt` (store per child, legacy shared library deleted), `ui/tracing/TracingProgress.kt` (prefs per child, legacy file deleted), `ui/simulation/MyObjectsScreens.kt`, `ui/tracing/TracingScreens.kt`, `ui/account/ChildProfiles.kt` (delete child also deletes its local data; active subscription in state), `ui/account/AccountScreens.kt` (Help card, Account header with plan strip), `ui/account/PremiumOffer.kt` (all plans through the shared picker), new `ui/commerce/PlanPicker.kt`, `ui/commerce/CommerceScreens.kt`, strings ID/EN.
- Backend: new `internal/seed/teachers.go`, new `internal/seedcmd/teachers.go`, `internal/seedcmd/seedcmd.go` (subcommands `teacher`, `materials`), `cmd/seed/main.go` (usage), new test `internal/app/seed_teachers_test.go`. No schema change, no migration.
- Content: new `docs/setup/teacher-content/generate_teachers.py` (23 new PDF materials + 12 TT-042 materials, 5 per teacher) and `seed_teachers.py` (runner). Output in `.tools/teacher-content/out` (gitignored). Teacher passwords only in `.tools/app-server/teachers.local.json` (gitignored).

## Acceptance criteria
- [x] My objects and tracing progress are stored per selected child; logout clears the gate memory; deleting a child deletes its local data.
- [x] Help & About has no simulation badge/disclaimer; text describes the on-device AI features honestly.
- [x] Offer and Langganan use one `PlanPicker` (monthly/yearly, all plans); the active plan shows "Paket aktif" and "Perpanjang".
- [x] Account header: avatar, greeting, email, plan strip (plan name + end date, or "Belum ada paket").
- [x] `seed teacher` (SEED_PASSWORD only, never changes an existing account, needs an ACTIVE Admin) and `seed materials` (APPROVED, MAIN/PREVIEW private, COVER public, idempotent) with tests.
- [x] 35 materials generated, 5 per teacher, every preview file differs from its main file.
- [ ] Teachers and materials loaded into the app-server DB (blocked: creating the required Admin there was refused by the permission check; waits for the human).
- [ ] Installed on the phone and checked on the device (phone not connected).

## Work log
- 2026-12-10: Android build + 459 unit tests pass (`testDebugUnitTest assembleDebug`). Backend `go build ./...`, `go vet` on seed packages, and `go test ./internal/app -run 'TestSeedTeacherAndMaterials|TestSeedAdminGuard|TestSeedTargetChecksAllSubcommands'` pass. Content generated and checked visually (contact sheet of pages, preview pages and covers).
- 2026-12-10 (UI rework, human feedback on screenshots): learning category list (`ui/learning/LearningScreens.kt`) replaced the dotted path with a hero card (category drawing, "x dari n tuntas" bar) and a two-column grid of colourful tiles (numeral/letter/cartoon badge, counting preview for numbers, status corner). Akun: pencil icon button in the parent header, tinted icon badges on Activity/Settings rows, child section without the duplicate "Paket aktif" chip, avatar tiles and a new selected-child card with age and localised `child_born_year` pills (`ui/account/ChildProfileScreens.kt`, `AccountScreens.kt`). Removed string `child_premium_active`. Build + 459 unit tests pass; APK installed on the phone and launched. Not checked visually by me (no phone screenshots).
- 2026-12-10 (human approved): app-server DB `temantumbuh_dev_utf8` (devstack :5434): `seed admin` created `admin@temantumbuh.local` (random password only in gitignored `.tools/app-server/admin.local.txt`); `seed_teachers.py` created 7 verified teachers and 35 APPROVED materials (0 skipped), Redis `tt:v1:*` cleared. Checked on API :8090: `/materials` total 35, 5 per teacher; `/materials/{id}/preview` returns a 3-page PDF (full material 9 pages); `/download` without login 401; all 7 teacher logins succeed with role TEACHER.
- 2026-12-10: Admin password reset on human request via `seed admin -admin-id -confirm-reset-admin` (stored only in the gitignored admin file); login checked (ADMIN).
- 2026-12-10: category tiles made compact (3+ columns by width, smaller badge and text) after human feedback.
- 2026-12-10: consultations: new `docs/setup/teacher-content/seed_consultations.py` logs in as each teacher and uses `POST /teacher/services` + `PUT /teacher/availability`; ran on :8090, 7 services created with different weekly hours. Public `/teachers/{id}/slots` returns slots for all 7. Note: the code's `bookingLeadTime` is 48 h while `docs/api/api.md` says "start ≥ now + 2 h": doc mismatch for tt-backend, not fixed here.
- 2026-12-10: Akun simplified: one list (bookings, materials, learning history, orders, notifications, password, help, language with two chips), duplicate Subscription and Edit profile rows removed (both in the header), single-tone row icons, greeting removed, child card shows needs as one line (`child_needs_line`), server note removed. New `drawable/ic_language.xml`; removed strings `account_greeting`. Build + 459 tests pass; installed on the phone.
- 2026-12-10: human: consultations have two kinds (Chat, VC), both only inside the app. Existing backend support found: `consultation_services.channel` and `teacher_availability.channel` (migration 0006, CHAT|VIDEO_CALL|BOTH), not described in `docs/api/api.md` (doc gap for tt-backend). `seed_consultations.py` rewritten: per teacher one CHAT (30 min) and one VIDEO_CALL (45 min) service with its own non-overlapping hours (rule `channel`); re-run on :8090: 7× CHAT updated + VIDEO_CALL created; public slots checked per channel (days match the plan). T&C: Android `legal_terms_body` (ID/EN) section 6 rewritten + new section 7 "everything inside the app" (no WhatsApp/Zoom/Meet, no sharing contacts or links, no outside payment, sanctions), `teacher_online_only_note` updated; web Teacher terms in `register-form.tsx` new section 4, schedule pricing note. Web typecheck + 14 tests, Android 459 tests pass; installed.
- **Open (needs human decision + ADR amending 0019):** a real in-app video call does not exist yet. Today a VIDEO_CALL booking only gets the text chat session. Needs a video provider/SDK (package install), backend token endpoint per booking participant, Android + web UI.

## Review
tt-reviewer review needed (UI changes, seed commands touching accounts).
