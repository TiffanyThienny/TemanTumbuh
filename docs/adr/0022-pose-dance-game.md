# ADR 0022: Pose dance game ("Gerak & Joget"), on-device body pose estimation

The Android rhythm update keeps this camera and calibration flow. Top cues use the matching hand and bottom cues use the matching foot. An arrow shows the vertical direction. Camera landmarks keep the player's anatomical left/right identity when the preview is mirrored. A move must travel from its start position to its end position near the target beat, within 165 ms for Perfect or 420 ms for Good. The ten-song catalog combines original synthesized backing tracks with five bundled Indonesian vocal stems. The original lyrics and the eSpeak NG/FFmpeg rendering process are in `android/tools/render_dance_vocals.py`.

Status: accepted (2026-12-08, human approval in TT-036). Amends [ADR 0008](0008-object-detection-only-ai.md): body pose estimation for the dance game becomes the second allowed on-device AI capability. Everything else in ADR 0008 still applies. The deprecated finger-count gesture simulation stays deprecated, and this ADR does not revive it.

## Context
The human wants a movement game for children aged 3–6:
- a character on screen shows a move;
- the child copies it in front of the camera;
- the app checks the move and gives stars and points.

Songs are chosen from a list. Each move has its own score threshold. The game should train gross motor skills, coordination and balance, and adapt to each person's height.

The pasted idea mentioned MediaPipe Pose with TensorFlow.js (a web stack) and YOLO pose. The parent app is native Android.

## Decision
- **Model:** MediaPipe Pose Landmarker Lite, float16, version 1 (Apache-2.0), bundled in `assets`.
  - SHA-256: `59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a` (5.8 MB).
  - Source: `https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task`.
  - It runs through the existing `com.google.mediapipe:tasks-vision:0.10.35`, so no new dependency. VIDEO mode, one person, 33 landmarks.
  - YOLO pose was rejected by the human as heavier. It also carries an AGPL-3.0 licence and would need a separate TFLite runtime and post-processing.
- **No training, no dataset.** Each move is a hand-written template skeleton with deterministic scoring (`domain/pose/PoseGame.kt`):
  - joint angles (shoulder, elbow);
  - distances measured in the player's own torso lengths (knee lift, hip drop, ankle spread, wrists above the head).
- **Height adaptation:**
  - A calibration step needs head to feet visible, standing straight with hands down and still for 2 s. It records the torso length, standing hip height and shoulder width.
  - Angles and torso-relative distances make scores independent of body size and of the distance to the camera.
  - "Skip" calibrates from the current frame.
- **Moves:** hands up, airplane, clap above head, squat, stork (either leg, balance), jump and star.
  - Every choreography step has its own threshold (55–80) and hold time (0–2 s), and a beat window.
  - A move passes when the score stays at or above the threshold for the hold time inside its window.
  - Both arms or legs must take part in symmetric moves.
- **Music:** ten original songs at easy, medium, and lively tempos.
  - The accompaniment is synthesised on the device from note data (`SongSynth`). Selected songs mix in the pre-rendered vocal stems.
  - The music playback position is the game clock. Music can be turned off.
- **Flow:** choose song → calibrate → animated "Siap? 3, 2, 1, Mulai!" → dance → result.
  - During the dance, the guide character "Tumbu" shows the next move one beat early, and TTS speaks the cue.
  - The result gives 1–3 stars (1 for taking part, 2 for ≥ 50% of moves, 3 for ≥ 80%), points and a per-move list.
- **Privacy and safety:**
  - Uses the front camera (or the back camera when there is no front camera). Frames are analysed in memory only, during an active game. No photo, video or landmark is stored or sent.
  - Results are not persisted.
  - The screen tells the parent to clear space, stand the phone up 2–3 m away and stay with the child.
  - Leaving the app stops the camera and the music.
- **Honesty:** the scoring is real on-device inference plus deterministic rules, so it is not labelled as simulation. The UI never says "wrong", only "Ayo coba lagi!".

## Consequences
- The APK grows by about 5.8 MB. No backend, API, schema or web change.
- Accuracy depends on light, clothing, framing and how much of the body is visible. Very small children far from the camera may be detected less reliably.
- Thresholds are starting values to tune after manual QA on real devices.
- Results are not saved. A history or backend learning-session record would need a new task (and the ADR 0007 child-profile rules).
- The ADR 0009 parent gate (target state, TT-012) should cover this camera too, once it exists.
