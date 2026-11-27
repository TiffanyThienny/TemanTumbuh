# Android test results

Environment: Windows, workspace-local JDK 17 (`.tools\jdk17`) and Android SDK (`.tools\android-sdk`).

## Commands

Run from `android/`:

```powershell
$env:JAVA_HOME="c:\1. PROJECT\MobileApp\.tools\jdk17"
$env:ANDROID_HOME="c:\1. PROJECT\MobileApp\.tools\android-sdk"
.\gradlew.bat testDebugUnitTest --console=plain   # BUILD SUCCESSFUL
.\gradlew.bat assembleDebug --console=plain       # BUILD SUCCESSFUL, app/build/outputs/apk/debug/app-debug.apk
```

## JVM unit tests (`app/build/test-results/testDebugUnitTest/*.xml`)

| Suite | Tests | Failures | Errors |
|---|---|---|---|
| data.api.ApiContractTest (MockWebServer + real backend JSON) | 18 | 0 | 0 |
| data.auth.TokenAuthenticatorTest (MockWebServer) | 4 | 0 | 0 |
| data.repository.LearningRepositoryTest (fake API + fake DAO) | 6 | 0 | 0 |
| domain.learning.LearningItemMapperTest | 6 | 0 | 0 |
| domain.learning.LearningLanguageMappingTest | 4 | 0 | 0 |
| domain.navigation.DeepLinkParserTest | 3 | 0 | 0 |
| domain.payment.PaymentStatusMapperTest | 4 | 0 | 0 |
| domain.simulation.SimulatedRecognizersTest | 7 | 0 | 0 |
| domain.tts.TtsDecisionTest | 5 | 0 | 0 |
| ui.auth.LoginViewModelTest | 4 | 0 | 0 |
| **Total** | **61** | **0** | **0** (0 skipped) |

Coverage highlights:
- Learning mapping: id/en word/sentence/speech selection and fallbacks; NUMBER quantity repeats emoji (capped at 20).
- Simulated recognizers: valid label → `Simulated` with `mode=SIMULATED`; invalid label and disabled config rejected without a server call; server `SIMULATION_DISABLED`/422 mapped; non-SIMULATED server mode → `Failed`.
- TTS: `LANG_MISSING_DATA`, `LANG_NOT_SUPPORTED`, init failure → text-only states with a notice.
- Payment: PENDING/PAID/FAILED/EXPIRED/CANCELLED/REFUNDED mapping; only `PAID` is success; checkout opens only while PENDING with a redirect URL.
- Deep links: `orders/{id}`, `bookings/{id}`, `materials/{id}`, `library`, `subscription`, `notifications`; unknown/malformed → `null` (callers do not navigate, so the user stays on home).
- Token refresh: 401 → one refresh → retry with new token; rejected refresh → session cleared, logout callback once, no loop; second 401 after refresh → no further refresh; refresh 5xx → session kept.
- Learning repository: online refresh of cache; offline / 5xx fallback to cache; empty cache → `Offline` error; 4xx no fallback.
- Login ViewModel: success, 401 message, offline message, local validation.

## API contract verification against the live backend

JSON was captured from the running backend (`http://127.0.0.1:58080/api/v1`, PostgreSQL + Redis, no MongoDB, no Midtrans) as the demo parent and stored in `app/src/test/resources/contract/` (tokens redacted). `ApiContractTest` decodes these samples through the production Retrofit interfaces and `AppJson` (`ignoreUnknownKeys`, `explicitNulls=false`, `coerceInputValues`), and checks request paths and bodies.

Captured live: login, `/me`, PATCH `/me`, learning categories, contents (NUMBER/LETTER/VOCABULARY/OBJECT), simulation config/gesture/object, marketplace categories, materials list/detail (with `access`), teachers list/detail/reviews/slots, plans, `/me/orders`, `/me/library`, `/me/subscription` (`data:null`), `/me/subscriptions`, booking create/get/list/cancel (`review:null`), notifications (parent list is empty, so the teacher list was captured for a non-empty sample; same DTO), unread count, read-all, preferences GET/PUT, devices POST/DELETE (204), and the error bodies 422/401/404, 503 `PAYMENT_NOT_CONFIGURED` and 503 `SERVICE_UNAVAILABLE` (learning sessions).

Derived from the Go DTOs (`contract/derived/`), because this environment cannot produce them: a paid order and a pending order with payment, an active subscription, a library entry, a refund, a booking with a review, and a learning session.

Mismatches fixed in the Android code:
- `GET /me/subscription` returns `{"data":null}` when there is none. `Envelope<Subscription?>` cannot decode this because Retrofit loses Kotlin nullability (a test proves it throws). It now uses `OptionalEnvelope<Subscription>`.
- `POST /bookings/{id}/review` returns the updated Booking. Before, it was decoded as `Review`, which would fail on the missing `rating`, so a successful review showed an error.
- PUT `/notifications/preferences` now sends only `{items}` (`UpdatePreferencesRequest`). The response model has `email_available`.
- Error `details` is parsed as any JSON value. Field errors are read only when it is an object, so other shapes no longer drop `code`/`message`.
- Fields added: Booking `price`, `payment_status`, `teacher_notes`, `created_at`; Service `is_suspended`; Refund `order_id`, `order_code`, `amount`, `review_note`, `reviewed_at`, `completed_at`, `created_at`; SimulationResult `event_recorded`; SimulationLabel `id`, `kind`, `is_active`; Material/Order `updated_at`; TeacherProfile `verified_at`; Subscription `created_at`.
- The server sends `""` (not null) for an empty `topic_note` or review `comment`. Booking detail and review cards now hide blank values.

## Not run

- Instrumented tests and Compose UI tests (`connectedAndroidTest`): no emulator/device available.
- FCM push delivery: no `google-services.json`, so the Google Services plugin is not applied and no real push was tested.
