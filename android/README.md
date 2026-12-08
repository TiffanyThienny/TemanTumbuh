# TemanTumbuh Android (Parent app)

Kotlin, Jetpack Compose (Material 3), Navigation Compose, CameraX, MediaPipe Tasks Vision, Retrofit + kotlinx.serialization, Coroutines, ViewModel, Room (learning content cache), DataStore (preferences), Android TextToSpeech, Firebase Cloud Messaging (optional), Chrome Custom Tabs (Midtrans checkout). Package `id.temantumbuh.app`, minSdk 26, target/compile SDK 35.

Architecture: MVVM. `ui/` (screens, components, theme from `docs/design/tokens.md`) → `domain/` (models, simulation recognizers, TTS decision, payment status mapping, deep links) → `data/` (Retrofit APIs, repositories, Room, DataStore, Keystore token store, OkHttp authenticator). Manual DI in `AppContainer`.

## Toolchain

The repo was built with a workspace-local toolchain in `../.tools/` (JDK 17, Android SDK platform 35, build-tools 35.0.0). Android Studio works too.

```powershell
$env:JAVA_HOME = "<path to JDK 17>"          # e.g. ..\.tools\jdk17\<jdk folder>
$env:ANDROID_HOME = "<path to Android SDK>"  # e.g. ..\.tools\android-sdk
.\gradlew.bat testDebugUnitTest --console=plain
.\gradlew.bat assembleDebug --console=plain   # app/build/outputs/apk/debug/app-debug.apk
```

## Backend URL

`BuildConfig.API_BASE_URL` comes from `temantumbuh.apiBaseUrl` in `local.properties` (or `-Ptemantumbuh.apiBaseUrl=...`), defaulting to `http://10.0.2.2:8080` (host machine from the emulator). Cleartext HTTP is allowed only in the debug network-security config; release builds require HTTPS.

## Features and honesty rules

- Parent accounts only. There is no child account, login, or profile.
- Learning: numbers (numeral + repeated emoji + "Satu gajah!"), letters, vocabulary, everyday objects; Indonesian/English; next/previous/replay; progress recorded through `/learning/sessions` (needs MongoDB on the server; otherwise the app shows that progress is not saved).
- TextToSpeech only (no audio files). Missing language data or engine errors switch to a text-only notice.
- **Belajar → Tebak Benda** opens live object detection after the parent activates it and grants camera permission. EfficientDet-Lite0 recognizes supported COCO classes on-device. Android TTS reads stable counts in the app language. Camera frames and results are kept in memory for the current session.
- The manual object demo and deprecated gesture demo keep the simulation badge, manual label selection, and preview-only camera. Admin can disable either simulation.
- Payments: `POST /orders` → open `payment.redirect_url` in a Custom Tab → on return call `POST /orders/{id}/refresh-status`. The status screen only shows what the server reports; a redirect is never treated as success.

### Try the object detector

1. Sign in as a parent. Open **Belajar → Tebak Benda → Aktifkan deteksi**, then allow camera access.
2. Point the rear camera at a chair or two bottles for about a second. Check the boxes, labels, counts, and one spoken result. Keep the view steady, then add or remove an object and listen for the changed count.
3. Turn **Bacakan hasil** off during speech and verify the camera keeps detecting. Leave the screen and check that the camera and speech stop. Set **Akun → Bahasa** to English to test the other voice. If the phone lacks that voice, install it in Android's text-to-speech settings.

## Firebase Cloud Messaging (optional)

`google-services.json` is not committed. The Google Services plugin is applied only when `app/google-services.json` exists; without it the app builds and runs, and in-app notifications still work (push is simply not delivered).

1. Create a Firebase project and add an Android app with package `id.temantumbuh.app`.
2. Download `google-services.json` to `android/app/` (ignored by git).
3. On the backend, create a service-account key with the Firebase Cloud Messaging role, store it outside the repo, and set `FCM_CREDENTIALS_FILE` (and optionally `FCM_PROJECT_ID`).
4. After login the app registers its token via `POST /devices` (also on token refresh) and removes it on logout. Notification taps open the `deep_link` (`orders/{id}`, `bookings/{id}`, `materials/{id}`, `library`, `subscription`, `notifications`).

## Google Play Billing compliance (decision required before a Play release)

Google Play's payments policy generally requires Google Play Billing for digital goods and subscriptions consumed inside an app distributed on Google Play. Teacher materials and subscriptions are digital content; consultations with a real teacher may be treated differently. This build uses Midtrans for Sandbox testing only. Before publishing on Google Play, review the current policy and record a decision (e.g. Play Billing for digital content, or web-only purchase) in `docs/adr/`.

## Tests

61 JVM unit tests (see `docs/qa/android-test-results.md`), including `ApiContractTest`, which decodes JSON captured from the live backend. Not run: instrumented/Compose UI tests (no emulator in this environment) and real FCM delivery.
