# TT-035: "Benda Kesayanganku": parents teach their own objects (few-shot, on device)

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-12-08

## Objective
Add a separate camera feature next to "Tebak Benda" (ADR 0020). A parent photographs objects of their own choosing, names them, and the app learns them on the device in seconds. In the live camera, the object in the centre frame is recognised and spoken in child-friendly words.

## Decisions (human, 2026-12-08)
- Separate feature, not merged into "Tebak Benda". It shares the camera, TTS and child-friendly wording.
- Few-shot recognition with a pre-trained image embedder, not training a CNN on the phone. "Training" means storing averaged embeddings per label.
- Model download approved: MediaPipe Image Embedder MobileNetV3 Small float32 v1 (4.1 MB, Apache-2.0). SHA-256 `bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40`.
- Limits: at most 20 objects and 10 photos per object; at least 3 photos before an object is used. Everything stays on the device: small photo thumbnails and embeddings in app-private storage. Nothing is sent to the backend. Deleting an object deletes its files.
- Recorded in ADR 0021.

## Files allowed to modify
- `android/app/src/main/assets/mobilenet_v3_small_embedder.tflite`, `..._LICENSE.txt` (new)
- `android/app/src/main/java/id/temantumbuh/app/domain/detection/MyObjects.kt` (new, pure logic)
- `android/app/src/main/java/id/temantumbuh/app/data/myobjects/MyObjectStore.kt` (new)
- `android/app/src/main/java/id/temantumbuh/app/ui/simulation/MyObjectsScreens.kt`, `CenterCropCamera.kt`, `ImageEmbedderEngine.kt` (new)
- `android/app/src/main/java/id/temantumbuh/app/ui/AppNavHost.kt`, `domain/navigation/DeepLinks.kt`, `ui/learning/LearningScreens.kt` (entry card)
- `android/app/src/main/res/values/strings.xml`, `values-en/strings.xml`
- `android/app/src/test/java/id/temantumbuh/app/domain/detection/MyObjectsTest.kt` (new)
- `docs/adr/0021-parent-taught-objects.md` (new), this task file, board row

## Acceptance criteria
- [ ] A parent can add, rename and delete objects, and add photos from the live camera or the gallery, or delete them.
- [ ] Recognition uses the centre of the camera frame. It is spoken only above a similarity threshold, with a margin over the second-best object and after a short stability time. Otherwise the app says it does not know the object yet.
- [ ] Data is on the device only; the UI says so and warns not to photograph children's faces.
- [ ] Unit tests cover the matching, prototype and stability logic. `assembleDebug` compiles.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-08 | main session (tt-android rules) | Model in assets (SHA-256 verified), `MyObjects.kt` (prototype, cosine matching with threshold 0.60 and margin 0.05, 400 ms stability, names), `MyObjectStore.kt` (app-private JSON plus thumbnails, atomic write), `ImageEmbedderEngine.kt`, `CenterCropCamera.kt` (guide square = embedded crop), `MyObjectsScreens.kt` (list, add/edit with camera or gallery, live guess with TTS), routes, Belajar entry card, ID/EN strings, ADR 0021 | `gradlew testDebugUnitTest --tests "id.temantumbuh.app.domain.detection.*" assembleDebug --offline`: BUILD SUCCESSFUL. MyObjectsTest 7/7, ObjectSpeechTest 6/6. Not yet tested on a device. The threshold 0.60 is a starting value; tune it after manual QA |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Created after the human approved the feature, the approach and the model download; IN_PROGRESS |
| 2026-12-08 | main session | Implemented, unit tests pass, APK builds; IN_REVIEW. Open: install and manual QA on the phone, threshold tuning, `tt-reviewer` (privacy, UI) |
