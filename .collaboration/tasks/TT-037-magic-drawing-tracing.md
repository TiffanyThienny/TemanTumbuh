# TT-037: "Menggambar Ajaib": tracing practice with adaptive levels

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-12-08

## Objective
The child follows dashed guides with a finger: lines, shapes, numbers and letters. The app scores the trace, turns the drawing "magic" on completion, gives stars and a parent report, and adapts the difficulty. It trains finger control and precision.

## Decisions (human, 2026-12-08, "oke boleh" to the proposed design)
- Scoring by geometry, no AI model (no ADR 0008 change).
- Product rule refined: the parent opens the activity and supervises; the child only draws on the practice screen (ADR 0023, `CLAUDE.md`).
- Content for now: lines, shapes, numbers and letters. Phase 1 and 2 together: scoring, magic animation, levels 1–5 with direction and stroke order, adaptive level and parent report.
- Later (not now): combined pictures (apple, fish, …), history, and free-drawing recognition only with a new approval.

## Files allowed to modify
- `android/app/src/main/java/id/temantumbuh/app/domain/tracing/Tracing.kt`, `Figures.kt` (new, pure logic)
- `android/app/src/main/java/id/temantumbuh/app/ui/tracing/TracingScreens.kt`, `TracingProgress.kt` (new)
- `android/app/src/main/java/id/temantumbuh/app/domain/navigation/DeepLinks.kt`, `ui/AppNavHost.kt`, `ui/learning/LearningScreens.kt` (entry card)
- `android/app/src/main/res/values/strings.xml`, `values-en/strings.xml`
- `android/app/src/test/java/id/temantumbuh/app/domain/tracing/TracingTest.kt` (new)
- `docs/adr/0023-tracing-practice.md` (new), `CLAUDE.md` (parent-guided rule), this task file, board row

## Acceptance criteria
- [ ] Belajar → "Latihan menggambar" → Menggambar Ajaib: 4 categories with level and stars. 47 figures (6 lines, 5 shapes, 0–9, A–Z).
- [ ] The canvas shows the guide per level, a green start dot with an arrow and stroke numbers, checkpoints that light up (levels 1–3), and live progress. "Hapus" and "Selesai" are available; it auto-finishes at 97% coverage.
- [ ] The score combines coverage, accuracy, direction (level 3+) and stroke order (level 4+). It gives 1–3 stars, an animated magic reveal with sparkles and a spoken line.
- [ ] The parent report shows each part, the time and a tip for the weakest part. The adaptive level suggests going up (the parent confirms) or steps down quietly. The parent can set the level.
- [ ] Progress is stored on the device only; no drawing is stored.
- [ ] Unit tests cover the figures, resampling, scoring per level, direction, order, live coverage, the magnet and the adaptive rules. `assembleDebug` compiles.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-08 | main session (tt-android rules) | `Tracing.kt` (resample, levels, `scoreTrace`, `coverage`, `magnetize`, `levelAdvice`, stroke DSL), `Figures.kt` (47 figures), `TracingProgress.kt` (SharedPreferences), `TracingScreens.kt` (home, category with level chips, canvas with touch input, magic reveal, result and parent report), routes, Belajar section and card, ID/EN strings, ADR 0023, CLAUDE.md | `gradlew testDebugUnitTest --tests "...tracing.*" --tests "...pose.*" --tests "...detection.*" assembleDebug --offline`: exit 0. TracingTest 11/11, PoseGameTest 15/15, MyObjectsTest 7/7, ObjectSpeechTest 6/6. A first-run failure was a real finding, fixed: a perfect "3" scored 99 because of direction jitter at the arc junction; direction is now smoothed and lenient. Not yet tested on a device |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Design approved; implemented, unit tests pass, APK builds; IN_REVIEW. Open: manual QA on the phone (touch feel, tolerances, letter shapes), `tt-reviewer` (UI/accessibility) |
