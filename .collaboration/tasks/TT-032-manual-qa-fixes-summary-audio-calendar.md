# TT-032: Manual QA fixes: session summary buttons, audio controls, booking calendar

- **Status:** IN_PROGRESS
- **Assigned:** main session / `tt-android`, `tt-backend`
- **Created:** 2026-12-02

## Objective
Fix three issues the human found in manual QA on the phone (2026-12-02, with screenshots).

## Findings (main session, from the code)
1. **Ringkasan Sesi** (`ui/learning/LearningScreens.kt` `SessionSummaryScreen`, `ui/AppNavHost.kt`).
   - "Belajar lagi" and "Kembali ke Beranda" do nothing.
   - `onHome = nav.navigateTop(Routes.HOME)` uses `popUpTo(HOME){saveState=true}` with `restoreState=true`. It saves the stack that holds the summary and restores it at once, the same bug TT-029 fixed for "Belajar lagi".
   - The "Belajar lagi" cause is not confirmed yet (`learnAgain` → `Routes.learning(category)` with `popUpTo(summaryRoute)`).
   - The human also wants the screen to look better.
2. **Audio controls on the learning card** (`LearningScreens.kt:460-510`, `AudioBar:689`).
   - `muted` only suppresses auto-play when the card changes; "Putar suara" still plays, so mute looks useless.
   - The speed toggle shows no audible difference.
   - Both must have a real effect, or be removed.
3. **Booking date picker** ("Pilih jadwal").
   - The human wants a month calendar, booking at most 1 month ahead, with days and times following the teacher's availability.
   - Today `GET /teachers/{id}/slots?service_id&from&days=1..14` returns free slots from the teacher's availability rules, and no backend limit on how far ahead exists.

## Decisions (human, 2026-12-02)
- **"Ya, dijaga backend."** Booking and reschedule more than 1 month ahead are refused by the backend with a new 422 code `BOOKING_TOO_FAR`, and slots beyond the limit are not returned.
  - The limit is the Asia/Jakarta date today + 1 calendar month, inclusive of that date, **capped at the month end**: Jan 31 → Feb 28/29, Mar 31 → Apr 30. This matches Java `LocalDate.plusMonths(1)`. Go's plain `AddDate(0,1,0)` would overflow into the next month, so the code deliberately does not use it (review L-2; do not "fix" it back).
  - This is a small contract addition, documented in `api.md`.
- The other fixes are UI only.

## Files allowed to modify
- **`tt-backend`:**
  - `backend/internal/app/consultations.go` (the limit in create, reschedule and slots);
  - the existing booking/slot test files, or a new `booking_limit_test.go`;
  - `docs/api/api.md`.
- **`tt-android`:**
  - `android/app/src/{main,test}/**`: learning summary and screens, the audio controls and TTS wrapper, the booking slot picker, `AppNavHost.kt`, strings (id and en).

## Files NOT allowed to modify
Migrations, seeds, payment code, `web/`, `.claude/`, `.kiro/`. No real database, and no service start or stop.

## Acceptance criteria
- [ ] "Belajar lagi" reopens the session's category and "Kembali ke Beranda" opens Home; both are tested at the navigation-logic level. The summary looks more polished (Warm Nature, illustration, clear hierarchy).
- [ ] Mute really silences all speech on the card, including "Putar suara" (disabled or showing a hint while muted), and the state is clear. The speed toggle audibly changes the TTS rate (for example 0.75 vs 1.0), applies to the next utterance, and is labelled.
- [ ] The booking screen shows a month calendar from today to today + 1 month. Days without free slots are disabled, days with slots are marked, and the times come from the slots API. The backend refuses `start_at` beyond the limit (`BOOKING_TOO_FAR`, tested) and omits those slots.
- [ ] Strings in id and en; `go vet`, the backend tests and `assembleDebug` pass.

## Review required
Yes (contract addition, UI).

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-02 | `tt-reviewer` | `docs/reviews/2026-12-02-TT-032.md`: approve with follow-ups; no Critical, High or Medium. Low findings:<ul><li>L-1: an unknown service plus a too-far date gives 422 (accepted).</li><li>L-2: the task text says `AddDate` (fixed by the main session).</li><li>L-3: calendar cells about 44dp wide on a 360dp phone (needs a device check).</li><li>L-4: dead `BOOKING_TOO_FAR` handling on slots.</li><li>L-5: the navigation plans are tested only as pure logic; device check needed.</li><li>L-6: the web Teacher reschedule has no max date (UX only).</li></ul>Reported: vet 0; `BookingLimit` 4 PASS; `ManualQaTT032Test` 13/13 | L-2 fixed. L-3 and L-5 are open until the human's device QA; L-4 and L-6 are optional follow-ups |
| 2026-12-02 | `tt-android` | Changes:<ul><li>`NavPlans.kt` (new): summary exits never save or restore; the Home tab never restores. Root cause for Home confirmed (`navigateTop` saveState/restoreState); "Belajar lagi" not reproduced in code, hardened the same way.</li><li>Summary redesign (`CelebrationArt`, stat tiles, tip, "Lihat riwayat").</li><li>Audio: `TtsController.setMuted`, the rate is set before each utterance (1.0 / 0.7), mute and speed persisted in DataStore, "Putar suara" disabled while muted.</li><li>`BookingCalendar` month grid (`bookingLimit = today.plusMonths(1)`, 3×14-day slot chunks, `BOOKING_TOO_FAR` handling).</li><li>21 new string keys in id and en; `ManualQaTT032Test` (13 tests).</li></ul>Reported: `assembleDebug compileDebugUnitTestKotlin` OK; full `testDebugUnitTest` 336 tests, 0 failures | APK 12-02 copied to `.tools\apk\app-debug-20261202-tt032.apk`. Not installed: the phone was disconnected again at 14:39. Review pending |
| 2026-12-02 | `tt-backend` | `consultations.go`:<ul><li>`bookingMaxDate`: Jakarta today + 1 month, capped at the month end.</li><li>`bookingCutoff`, `checkBookingHorizon`.</li><li>The slots are cut off at the limit.</li><li>Create and reschedule return 422 `BOOKING_TOO_FAR` with `details.max_date`, checked before any write.</li><li>The default `from` uses `s.now()`.</li></ul>New `booking_limit_test.go` (4 tests); `api.md` section "Booking limit (TT-032)". Reported: vet 0; targeted tests ok; full suite `-timeout 30m` exit 0 | Contract details forwarded to `tt-android`. Note: an unknown `service_id` with a too-far date gives 422 instead of 404 (accepted). The web Teacher reschedule may show this 422 (optional follow-up) |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-02 | main session | Created from the human's manual QA screenshots; decision: backend-enforced 1-month limit; IN_PROGRESS |
