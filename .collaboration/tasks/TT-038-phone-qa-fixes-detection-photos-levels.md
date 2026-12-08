# TT-038: Phone QA fixes: object detection quality and speech delay, My Objects photos, 10 tracing levels

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-12-08

## Objective
Fix what the human found on the phone:
1. "Tebak Benda" sometimes detects wrongly or not at all, and the voice is slow.
2. Photos cannot be added in "Benda Kesayanganku".
3. "Menggambar Ajaib" needs more levels.

## Root causes (from the code and the phone's logcat)
- **Photos:** `ImageEmbedderEngine.embed` closed the `MPImage` built on the caller's bitmap. MediaPipe then recycles that bitmap, and the thumbnail was made from the recycled bitmap. Logcat showed "Called getWidth() on a recycle()'d bitmap", so the add failed with the photo error. `PoseCamera` read the bitmap size after detection, which is the same class of bug.
- **Detection and voice:**
  - The voice waited for exactly identical raw counts for 400 ms. Raw EfficientDet-Lite0 counts flicker between frames (1/2/1 cups, one-frame false labels), so speech was late or never came.
  - The score threshold of 0.45 let wrong guesses through.
  - Every time an object left the frame, a long "nothing here" line was spoken, which delayed the next line.

## Changes
- `ImageEmbedderEngine.kt`: always embeds a private copy of the bitmap.
- `PoseCamera.kt`: reads the size before detection.
- `ObjectSpeech.kt`:
  - new `DetectionSmoother`: a label must be present in ≥ 3 of the last 5 frames (≤ 1 s old); the count is the most frequent count;
  - `StableObjectAnnouncement` waits 250 ms for objects and 2.5 s for an empty scene.
- `LiveObjectCamera.kt`:
  - score threshold 0.5;
  - boxes under 1% of the frame are ignored;
  - the voice and the counts use the smoothed result, and only steady labels are drawn.
- **Superseded by TT-039 (5 levels, one content type each).** Tracing had 10 levels (`Tracing.kt`, `TracingProgress.kt`, `TracingScreens.kt`, strings):
  - tolerance tightens from 0.10 to 0.038;
  - magnet on levels 1–3;
  - direction is judged from level 5 and stroke order from level 7;
  - level 9 shows a faint guide; level 10 shows only the start dot (`GuideStyle.START_ONLY`).
- Tests updated: `ObjectSpeechTest`, `TracingTest`.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-08 | main session (tt-android rules) | Changes above | `gradlew testDebugUnitTest --tests tracing/pose/detection assembleDebug --offline`: exit 0. TracingTest 12/12, PoseGameTest 15/15, MyObjectsTest 7/7, ObjectSpeechTest 7/7. Installed on the phone (RRGYB07QK0A, `adb install -r` Success). Not yet checked by the human on the phone |

## Open
- If EfficientDet-Lite0 is still not accurate enough after these fixes, the next step is a stronger model (for example EfficientDet-Lite2, about 3× slower). That is a model change, so it needs the human's approval and an ADR 0020 amendment.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Created from the human's phone QA, implemented, installed; IN_REVIEW |
