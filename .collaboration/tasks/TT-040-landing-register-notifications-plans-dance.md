# TT-040: Landing pages, register fixes, unread badge, three plans with AI trial, dance "Mulai!" fix

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-backend, tt-android, tt-web rules)
- **Created:** 2026-12-08

## Objective
Human request (2026-12-08), all five points:
1. A landing page in the app and on the web, with a good design that matches. Better web login/register screens that match the landing page.
2. The app register page: the rules were written twice. Make sure all rules are correct.
3. The notification badge shows the unread count, which goes down as notifications are read. Read and unread notifications look different.
4. Three subscriptions: materials only, AI only, AI + materials, with attractive names.
5. Gerak & Joget: after "3 2 1 Mulai!" the "Mulai!" text leaves the screen.

## Decisions (human, 2026-12-08)
- No new tables. Columns are added to the existing `subscription_plans` and `users` (migration 0007).
- Names: Pustaka Ceria (materials), Main Ajaib (AI), Tumbuh Lengkap (both).
- Prices: 49 000 / 49 000 / 89 000 per 30 days.
- The AI package covers Tebak Benda camera, Benda Kesayanganku, Gerak & Joget and Menggambar Ajaib, with a 3-day free trial. ADR 0024.

## Files changed
- **Backend:**
  - `migrations/0007_plan_access_and_ai_trial.{up,down}.sql`
  - `internal/app/access.go` (new), `access_test.go` (new)
  - `catalog.go`, `commerce.go`, `materials.go`, `server.go`
  - `internal/seed/seed.go`, `seed_reference_test.go`
  - `docs/api/api.md`, `docs/database/erd.md`
- **Android:**
  - `domain/model/Models.kt`, `data/api/Apis.kt`, `data/repository/Repositories.kt`
  - `data/demo/DemoRules.kt`, `DemoServices.kt`, `AppContainer.kt`
  - `ui/access/AiAccess.kt` (new), `ui/landing/LandingScreen.kt` (new)
  - `ui/AppNavHost.kt`, `domain/navigation/DeepLinks.kt`
  - `ui/auth/AuthScreens.kt`, `AuthRules.kt`
  - `ui/commerce/CommercePorts.kt`, `CommerceViewModels.kt`, `CommerceScreens.kt`
  - `ui/marketplace/StoreViewModels.kt`, `MarketplaceScreens.kt`
  - `ui/home/HomeScreen.kt`, `ui/notifications/NotificationsScreen.kt`, `ui/motion/MotionScreens.kt`
  - strings ID/EN
  - test `domain/access/PlanAccessTest.kt` (new)
- **Web:**
  - `src/app/page.tsx` (landing), `src/app/(auth)/layout.tsx`, `login/login-form.tsx`, `register/register-form.tsx`, `auth-forms.test.tsx`
  - `src/components/landing/nature-scene.tsx` (new), `src/components/ui/button-styles.ts` (new), `button.tsx`
  - `src/lib/auth/route-access.ts`, `auth.test.ts`, `src/lib/api/types.ts`, `src/app/admin/subscriptions/page.tsx`
- **Docs:** `docs/adr/0024-three-monthly-plans-and-ai-trial.md`, this task, board, checklist, CLAUDE.md

## Acceptance criteria
- [ ] App: a signed-out start shows the landing page (Tumbu, features, steps, trial note, "Daftar gratis" / "Saya sudah punya akun"). Web: `/` shows the landing page for visitors, with live plans from the API; Teachers and Admins are redirected to their dashboard. Login and register share the landing look and link back.
- [ ] App register: the password rules appear once (checklist); the field error points to it; the terms row names the documents once. The rules match the backend (`passwordPolicy`, `normalizePhone`, name 2–100). Legal texts describe the real rules (plans, trial, camera on device, Midtrans).
- [ ] The bell badge follows the server unread count and drops at once on each read or "mark all". In demo mode the read writes reach the server. Unread rows are grouped first with a sage panel, edge bar, bold title and "Baru"; read rows are muted.
- [ ] Three plans with `access`; `/me/access` and `/me/ai-trial` behave as in ADR 0024; materials only via MATERIALS/ALL; the four features are behind the gate with the trial and plan buttons; the Admin form sets `access`.
- [ ] Dance: "Mulai!" disappears about 0.8 s after the music starts.
- [ ] Backend, Android and web tests pass; APK and web build succeed.
- [ ] Manual QA on the phone; `tt-reviewer` (payments/entitlements, schema, contract, UI): mandatory.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-08 | main session | All files above | `go vet ./...` clean. `go test ./... -count=1`: new `TestPlanAccessMaterialsAIAndAll`, `TestAITrialOncePerAccount`, `TestAdminPlanAccessField`, `TestReferenceSeedValues`, `TestSubscriptionActivationAndExpiry` pass. 4 failures in files this task did not touch (pre-existing, from earlier commits): `TestChildProfileRequiresSubscriptionNoLock` and `TestChildProfileParallelCreateSubscriptionCheck` (code allows 1 free profile since bc37737, tests expect 0); `TestPhoneNormalisation` (`+12025550123` now accepted as an international number); `TestTokenVersionBumpsRevokeRefreshTokens` (5 `token_version` bumps found, expected 3: the unverified re-register in `users.go:220` and the password reset in `auth_reset.go:221` need an R-01 re-audit). Android `testDebugUnitTest assembleDebug`: 440 tests, 0 failures. Web: typecheck 0, lint 0 errors, vitest 228/228, `next build` OK. Not installed on the phone (adb shows no device) |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Human approved applying it to the demo DB. pg_dump `.tools/backups/temantumbuh_demo-before-0007-20261208-161150.dump`; `seed migrate -confirm-existing-data temantumbuh_demo` applied 0007; `seed reference` gave Pustaka Ceria (MATERIALS 49 000), Main Ajaib (AI 49 000), Tumbuh Lengkap (ALL 89 000). Demo API restarted on 8081 (ready 200); the stale `tt:v1:plans:active` key (Redis index 1, written by the old binary) was deleted, then `/subscription-plans` showed the three plans. Finding: `seed reference` does not invalidate the plans cache. `/me/access` and `/me/ai-trial` answer 401 without a token (routes live). APK installed on RRGYB07QK0A, `adb reverse tcp:8081`, launched. Phone QA by the human still open |
| 2026-12-08 | main session | Implemented; IN_REVIEW. Open: apply migration 0007 and `seed reference` to the demo database (needs a restart of the demo API, not done without approval), phone QA, `tt-reviewer` |
