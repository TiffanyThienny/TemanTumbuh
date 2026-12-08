# ADR 0008: Object Detection is the only AI feature; gesture phased out; simulation first

The approved live Android implementation is recorded in [ADR 0020](0020-on-device-object-detection.md). The original simulation rules below continue to apply to the manual demo.

**Amended 2026-12-08 ([ADR 0022](0022-pose-dance-game.md), TT-036):** with the human's explicit approval, on-device body pose estimation for the "Gerak & Joget" dance game is a second allowed AI capability. The finger-count gesture simulation stays deprecated as described below.

Status: accepted (2026-11-16, human decisions D5 and D6 in TT-005; refined the same day by O3, O10, O11 and O15, and by the TT-014 explicit-approval rule). Refines the AI rule in `CLAUDE.md` and `docs/architecture/architecture.md` §9. Leaves the real-model rule ("real on-device AI needs the human's approval and a new ADR") in place for TT-014.

Context: the app has two simulated AI features, gesture (finger count) and object recognition. Both are driven by a label the parent picks; no camera frame is analysed and no model exists (TT-004 audit §4). The revised concept has exactly one AI feature, Object Detection: the parent points the camera at a real household object, and the app shows what was detected and how to teach it.

Decision:
1. **Scope.** Object Detection is the only AI capability.
   - The concept defines its output as: object name, bounding box, detection confidence and, where supported, an object category.
   - The result links to educational content, teaching instructions and suggested parent–child activities.
   - No other AI feature is added: no gesture or hand-landmark recognition, sign language, face recognition, OCR, chatbot, generative AI, or separate recommendation or classification models.
   - Turning a detected label into teaching text with ordinary deterministic logic is business logic, not a second AI feature, and is never presented as one.
2. **Gesture phase-out.** Gesture recognition is deprecated and removed gradually, not in one step. Until it is removed, existing gesture code keeps working and stays labelled as simulation. No new gesture work is started. The phase-out is gradual (O3) and starts in TT-006 (O15). The approved TT-005 plan does not fix the exact order of the later stages; each stage is specified in its own task.
3. **Simulation first.** In the first stage Object Detection may be simulated.
   - A simulated result keeps `mode: "SIMULATED"`, the "Simulasi AI · Mode Demo" badge and the disclaimer "Hasil ini adalah simulasi, bukan prediksi AI sungguhan." (`docs/design/design-system.md` §5).
   - A result may be shown as real only when it comes from a real model whose TT-014 scope the human explicitly approved.
   - Simulated input (O11): the parent picks the object label, and the app shows a **simulated** bounding box for it. No real camera frame is analysed before that explicit approval.
   - The detection contract, meaning the API and data shape, is defined in TT-009 (O10).
4. **Real model.** The choice of a real detector is made in TT-014, under its own ADR, after evaluating:
   - the dataset source and licence;
   - class labels;
   - training or fine-tuning;
   - evaluation metrics;
   - model export and on-device performance.
   **TT-014 is a future task, not an authorization.** Real on-device Object Detection must not begin until the human explicitly approves the TT-014 implementation scope. That approval must cover:
   - selecting or creating a model;
   - selecting, collecting or downloading a dataset;
   - training or fine-tuning;
   - adding or downloading ML dependencies (MediaPipe, ML Kit, TensorFlow Lite or others);
   - integrating a model;
   - running real camera-frame inference.

   Until then **none** of these is allowed. Object Detection stays an honest simulation: no model is selected, created or integrated; no dataset is collected or downloaded; nothing is trained; no ML library or AI API is added or downloaded; and nothing claims that real inference exists.

Reason: one honest, well-scoped AI feature matches the product goal (using real objects at home as learning media), and avoids claiming capabilities that do not exist. Simulating first lets the flow, the UI and the contract be built and tested without waiting for a model.

Consequences:
- **Target state; implementation pending in later tasks.**
  - Today the backend, Android and web still contain gesture simulation (`backend/internal/simulation/simulation.go`, `POST /simulation/gesture`, the Android gesture route and screen, and the web gesture toggle).
  - The object flow is a label picker without bounding box, confidence or category.
  - A detection-shaped contract (TT-009) and UI (TT-013) are needed.
- CameraX keeps binding Preview only until the human explicitly approves frame analysis in the TT-014 scope. The camera itself is initialised only after the parent gate succeeds (ADR 0009).
- Docs that describe gesture now mark it deprecated.
