# ADR 0021: Parent-taught objects ("Benda Kesayanganku"), few-shot recognition on the device

Status: accepted (2026-12-08, human approval in TT-035). Extends [ADR 0020](0020-on-device-object-detection.md) and stays within the Object Detection only scope of [ADR 0008](0008-object-detection-only-ai.md): it recognises objects only.

## Context
The COCO detector (ADR 0020) knows 80 fixed classes. Parents want the app to recognise the child's own things, such as a specific doll or cup, from a few photos taken in the app. Training a CNN on the phone needs many images and much time, and gives poor results from a handful of photos.

## Decision
- **A separate feature**, "Benda Kesayanganku" / "My Favourite Things", next to "Tebak Benda". It reuses the camera (CameraX), text-to-speech and the child-friendly announcement style. The COCO detector is not changed.
- **Few-shot recognition with a pre-trained embedder.** The model is MediaPipe Image Embedder MobileNetV3 Small, float32, version 1 (Apache-2.0), bundled in `assets`. SHA-256: `bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40`. Source: `https://storage.googleapis.com/mediapipe-models/image_embedder/mobilenet_v3_small/float32/1/mobilenet_v3_small.tflite`.
  - Each photo is turned into an L2-normalised embedding.
  - "Training" means computing one prototype per object: the normalised mean of its photo embeddings. It takes seconds, with no gradient training and no dataset download.
  - Recognition embeds the centre square of the live frame. It compares the result with every prototype by cosine similarity. It reports the best object only if:
    - the similarity is at least the threshold;
    - it beats the second-best object by a margin;
    - the same result stays stable for a short time.

    Otherwise nothing is claimed.
- **Limits:** at most 100 objects (raised from 20 at the human's request on 2026-12-09, TT-045) and 10 photos per object. An object is used only once it has at least 3 photos.
- **Privacy:**
  - Photos are taken only from the centre square of the camera, or chosen from the gallery.
  - Only small thumbnails (≤ 256 px JPEG) and embeddings are kept, in app-private storage. They are never sent to the backend and are not part of backups (app-private files).
  - Deleting an object deletes its files. Live frames stay in memory.
  - The UI says the data stays on the device and asks parents not to photograph children's faces. This follows the spirit of ADR 0007: no child photos.
- **Honesty:** the UI says the app recognises only the objects the parent taught and can be wrong. Results come from a real on-device model, so they are not labelled as simulation.

## Consequences
- The APK grows by about 4 MB. No backend, API, schema or web change.
- Accuracy depends on light, background and how different the objects look. Very similar objects can be confused.
- Data is per device and is lost when the app is uninstalled. Syncing across devices would need a new decision.
