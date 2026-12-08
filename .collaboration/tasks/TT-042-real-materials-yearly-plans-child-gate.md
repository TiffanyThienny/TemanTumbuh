# TT-042: Real demo materials, yearly plans, child-profile gate, camera and My Objects UI

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-backend / tt-android rules)
- **Created:** 2026-12-08

## Objective
The human's 7-screenshot request of 2026-12-08:
1. Make the Tebak Bendaku play screen easier to read.
2. Rework the My Objects list as a gallery that shows 4 objects, then "Lihat semua".
3. Make the Tebak Benda start screen less wordy and move the start button within thumb reach.
4. Replace the dummy store materials with real files: PDF for worksheets and picture stories, MP4 for learning videos, MP3 for songs and audio.
5. Require a child profile before any learning menu opens.
6. Rework the material detail screen so every material shows its real contents.
7. Rework the subscription screen with monthly and yearly offers and prices that match the benefits.

## Scope
In scope: Android UI, demo content, the demo DB materials, the reference plans seed, and the docs listed below.
Out of scope:
- Server-side enforcement of the child-profile rule (it is an app-flow rule).
- Any schema change.
- The main DB `temantumbuh_utf8` and the API on port 8080.

## Files allowed to modify
- `android/app/src/main/java/id/temantumbuh/app/`:
  - `ui/access/ChildGate.kt` (new)
  - `ui/AppNavHost.kt`
  - `ui/simulation/CameraStartParts.kt` (new)
  - `ui/simulation/ObjectDetectionScreen.kt`
  - `ui/myobjects/MyObjectsScreens.kt`
  - `ui/marketplace/MarketplaceScreens.kt`
  - `ui/marketplace/MaterialMediaScreen.kt` (new)
  - `ui/commerce/CommerceScreens.kt`
  - `ui/commerce/CommerceFormat.kt`
  - `ui/commerce/CommerceViewModels.kt`
  - `data/repository/PublicMedia.kt` (new)
  - `data/repository/MaterialDownloader.kt`
  - `data/demo/DemoServices.kt`
  - `AppContainer.kt`
  - `domain/navigation/DeepLinks.kt`
- `android/app/src/main/res/values*/strings.xml`
- `android/app/src/test/.../DemoServicesTest.kt`
- `android/app/src/test/.../StoreTT027Test.kt`
- `backend/internal/seed/seed.go`
- `backend/internal/app/seed_reference_test.go`
- `docs/setup/demo-content/` (new)
- `docs/adr/0024-*.md` (amendment)
- `CLAUDE.md`
- this task file and the board row

## Files NOT allowed to modify
- `.kiro/`
- `.claude/agents/`
- `.collaboration/AGENT_MATRIX.md`
- migrations
- `temantumbuh_utf8`

## Decisions (human, 2026-12-08)
- **Material source.** The human chose "Mix: I make + download". In the end everything was made offline (`docs/setup/demo-content/README.md`) and nothing was downloaded.
- **Dummy data.** The human chose "Delete materials + their history". The old demo materials were deleted together with their orders, entitlements, commissions and refunds. Teacher and Parent accounts stay.
- **Yearly plans.** The human asked for monthly and yearly plans, with prices chosen by the main session. Monthly: 59 000 / 69 000 / 99 000. Yearly = 10 × monthly. ADR 0024 is amended, and this supersedes the "monthly only" rule of ADR 0010.
- **Child-profile rule.** A Parent needs at least one child learning profile before any learning menu opens. This was added to the CLAUDE.md product rules.

## Acceptance criteria
- [x] 12 real materials, 3 per type (WORKSHEET PDF, PICTURE STORY PDF, VIDEO MP4, AUDIO MP3). Each has a cover and a free preview; each is APPROVED in the demo DB and listed by the demo API. The preview returns 200.
- [x] The old demo materials and their history are deleted. A pg_dump backup was taken first (`.tools/backups/temantumbuh_demo-before-tt042-20261208-180524.dump`). Old storage files are removed and the cache is cleared.
- [x] Material detail:
  - shows the real cover;
  - shows a type-specific contents card with a preview button;
  - plays video and audio in the app (with FLAG_SECURE);
  - opens PDFs in the existing viewer.
- [x] Subscription screen:
  - Bulanan / Tahunan switch;
  - plan cards with the price, the per-month equivalent, the saving and the benefits.
- [x] Reference seed: 6 active plans. The demo DB was updated to the same prices and plans.
- [x] ChildGate in front of Belajar, the learning categories, tracing, the camera features, My Objects and dance.
- [x] Tebak Benda start screen: picture steps, object-group tiles (tap for the names), and a sticky bottom bar with the sound switch and the start button.
- [x] My Objects: 2-column gallery, 4 objects then "Lihat semua (n)". Each card shows the photo count, a ready badge and thumbnails.
- [x] Tebak Bendaku play screen: photo avatars, picture steps, and the start button in the bottom bar.
- [ ] Phone QA by the human.
- [ ] tt-reviewer review (UI and contract).

## Test requirements
- `android/`: `.\gradlew.bat testDebugUnitTest assembleDebug --offline --console=plain`
- `backend/`: `go test ./internal/app -run "TestSeedReference" -count=1`

## Review required
Yes: plan seed and UI changes (protocol section 3).

## Known risks
- The child gate is UX only. The backend still serves learning endpoints to a Parent without a profile.
- Video and audio play from the app's private cache. A preview file stays there until the cache is cleared.
- The materials were made by the main session, not by real teachers. They are demo content and are labelled with the seeded demo teacher names.
- Known backend test failures that were already failing before this task: TestChildProfileRequiresSubscriptionNoLock, TestChildProfileParallelCreateSubscriptionCheck, TestPhoneNormalisation, TestTokenVersionBumpsRevokeRefreshTokens.

## Work log
- 2026-12-08 main session:
  - **Demo content.** Ran `generate.py` and `load_demo.py`: "materials now: 12 | old files removed: 32 | cache keys cleared: 14". The demo API lists all 12 materials, each with a cover and a preview.
  - **Plans.** Changed the seed and its test. The targeted backend tests pass; the only failures are the 2 known child-profile tests.
  - **Android.**
    - First run: `testDebugUnitTest` 441 tests, 1 failure (`onlyMonthlyPlansCanBeSimulated`, now intentionally out of date). The test was rewritten for monthly + yearly, and yearly helper tests were added.
    - Re-run: **442 tests, 0 failures**; `assembleDebug` exit 0.
  - **Phone install.** Not done yet: adb listed no device at the time.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Created, implemented, IN_REVIEW |
