# TT-036: "Gerak & Joget": pose dance game with music (MediaPipe Pose, on device)

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-12-08

## Objective
Add a camera movement game. A guide character shows a move to music, the child copies it in front of the camera, and the app scores the move on the device and gives stars and points. It trains gross motor skills, coordination and balance, and adapts to each player's height.

## Decisions (human, 2026-12-08)
- Approved the feature and changing the "Object Detection only" AI rule (ADR 0008 amended, ADR 0022).
- Model: MediaPipe Pose (Landmarker Lite), not YOLO ("lebih berat"). Using it implies the model download, done from Google's official bucket (Apache-2.0, SHA-256 in ADR 0022).
- Wanted: song selection, different moves per song with different score thresholds, height adaptation, and an animated "ready 3 2 1" countdown.
- Not answered, defaults chosen and reported:
  - Music source: original melodies synthesised on the device, so no copyrighted files. Real tracks can replace them later.
  - Scope: phase 1 and 2 together (calibration, 7 poses, 3 songs, a music on/off switch).

## Files allowed to modify
- `android/app/src/main/assets/pose_landmarker_lite.task`, `pose_landmarker_lite_LICENSE.txt` (new)
- `android/app/src/main/java/id/temantumbuh/app/domain/pose/PoseGame.kt`, `SongSynth.kt` (new, pure logic)
- `android/app/src/main/java/id/temantumbuh/app/ui/motion/PoseCamera.kt`, `SongPlayer.kt`, `DanceBuddy.kt`, `MotionScreens.kt` (new)
- `android/app/src/main/java/id/temantumbuh/app/domain/navigation/DeepLinks.kt`, `ui/AppNavHost.kt`, `ui/learning/LearningScreens.kt` (entry card)
- `android/app/src/main/res/values/strings.xml`, `values-en/strings.xml`
- `android/app/src/test/java/id/temantumbuh/app/domain/pose/PoseGameTest.kt` (new)
- `docs/adr/0022-pose-dance-game.md` (new), `docs/adr/0008-object-detection-only-ai.md` (amendment note), `CLAUDE.md` (AI rule lines), this task file, board row

## Acceptance criteria
- [ ] The parent picks one of 3 songs (easy, medium, lively) and can turn music and the guide voice on or off. A safety and privacy notice is shown.
- [ ] Calibration measures the player standing (head to feet, still for 2 s), or is skipped. Scores use angles and torso-relative lengths, so they do not depend on height or distance.
- [ ] An animated "Siap? 3, 2, 1, Mulai!" countdown with voice runs before the music starts.
- [ ] During the dance, the guide character shows each move one beat early with a spoken cue. The live score and target are shown. A move passes at or above its own threshold for its hold time; "Hebat!"/"Bagus!"/"Ayo coba lagi!" feedback is given.
- [ ] The result shows 1–3 stars, points and a per-move list, with "Main lagi" and "Pilih lagu lain".
- [ ] Frames stay in memory only; leaving the app stops the camera and the music.
- [ ] Unit tests cover the scoring, height invariance, calibration, judging, stars, the song timeline and the synth. `assembleDebug` compiles.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-08 | main session (tt-android rules) | Model in assets (SHA-256 recorded); `PoseGame.kt` (templates, scoring for 7 poses, calibration, songs, `StepJudge`, stars/points); `SongSynth.kt`; `PoseCamera.kt` (front camera, VIDEO-mode landmarker on a worker thread, mirrored skeleton overlay); `SongPlayer.kt` (`DanceClock`: AudioTrack stream, playback position as clock); `DanceBuddy.kt` (animated guide character); `MotionScreens.kt` (menu, calibration, animated countdown, dance, result); route, Belajar card, ID/EN strings; ADR 0022, ADR 0008 amendment, CLAUDE.md | `gradlew testDebugUnitTest --tests "id.temantumbuh.app.domain.pose.*" --tests "id.temantumbuh.app.domain.detection.*" assembleDebug --offline`: exit 0. PoseGameTest 15/15, MyObjectsTest 7/7, ObjectSpeechTest 6/6. Two first-run failures were real findings, fixed: one arm alone passed "hands up" and "airplane"; a test frame gap. Not yet tested on a device; thresholds are starting values |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Design approved by the human (MediaPipe Pose, countdown animation); implemented, unit tests pass, APK builds; IN_REVIEW. Open: install and manual QA on the phone (detection quality for small children, threshold tuning, audio sync), `tt-reviewer` (privacy, UI/accessibility) |
