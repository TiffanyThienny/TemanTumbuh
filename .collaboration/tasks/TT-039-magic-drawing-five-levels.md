# TT-039: "Menggambar Ajaib": 5 levels with their own content, nicer screens

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-12-08

## Objective
Human request (2026-12-08): "levelnya cuman 5 aja dan di tiap level itu isinya beda beda dan kamu benerin tampilannya biar bisa enak diliat". Replace the 10-level ladder (TT-038) with 5 levels, one content type each, and redesign the tracing screens.

## Decisions
- Level 1 lines, 2 shapes, 3 numbers, 4 letters, 5 pictures (new: house, sun, fish, apple, flower, boat). Rules per level in ADR 0023 (amended).
- A level opens at 6 stars in the previous level; parent switch "Buka semua level".
- Help mode per level replaces stepping down; it turns on after 2 tries below 50 and can be switched off.
- Still geometry only, no AI, no backend change.

## Files allowed to modify
- `android/app/src/main/java/id/temantumbuh/app/domain/tracing/Tracing.kt`, `Figures.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/tracing/TracingScreens.kt`, `TracingProgress.kt`
- `android/app/src/main/res/values/strings.xml`, `values-en/strings.xml`
- `android/app/src/test/java/id/temantumbuh/app/domain/tracing/TracingTest.kt`
- `docs/adr/0023-tracing-practice.md`, this task file, TT-038 note, board rows

## Acceptance criteria
- [ ] Home shows 5 level cards (colour per level, star progress, preview, lock with the stars still needed) and the parent unlock switch.
- [ ] A level opens a grid of its figures with best stars and the help switch.
- [ ] The play screen shows the level pill, the canvas with a coloured frame, start dots, arrows, stroke numbers, live progress, the magic reveal, the result card, the unlock/suggest/help banners, the parent report and "Lanjut: <next figure>".
- [ ] Unit tests cover 5 levels, pictures, unlocking, help mode and advice; `assembleDebug` compiles.
- [ ] Manual QA on the phone.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-08 | main session (tt-android rules) | `TraceLevel` (5 levels, `helped()`, `isUnlocked`), `levelAdvice(helpOn)`, `Figures.PICTURES`, `TracingProgress` rewrite (per-level help and recent scores, unlock all), `TracingScreens` rewrite, ID/EN strings (old level strings removed), `TracingTest` rewritten | `gradlew testDebugUnitTest --tests "...tracing.*" --tests "...pose.*" --tests "...detection.*" assembleDebug --offline`: exit 0. TracingTest 13/13, PoseGameTest 15/15, MyObjectsTest 7/7, ObjectSpeechTest 7/7. The first run had 2 failures from test assumptions (offset 0.05 is inside the level 5 tolerance 0.06; level 2 coverage of a half line is 61%); tests adjusted to offset 0.08 and range 45–65. Install: phone not connected to adb at the time; not yet tested on a device |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Implemented; tests pass; APK builds; IN_REVIEW. Open: install and manual QA on the phone, `tt-reviewer` (UI/accessibility) |
