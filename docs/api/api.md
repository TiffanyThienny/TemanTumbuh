# TemanTumbuh REST API Contract v1

Owner: temantumbuh-backend. Clients (Android, Web) consume this contract; request missing endpoints from the backend instead of inventing them. Breaking changes are announced before they are made.

## Revised concept: target state and deprecations (TT-005, 2026-11-16)

This contract still documents what the running backend implements. Items affected by the revised concept are annotated where they appear. Except for child learning profiles (implemented in TT-030), none of the target states below is implemented yet; deprecated items still work as documented.

- **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work. This covers `POST /simulation/gesture`, the `GESTURE` session category, the `GESTURE` simulation result kind and label kind, `finger_count`, the gesture fields in `/simulation/config`, `/admin/settings` and `/admin/simulation/stats`. See [ADR 0008](../adr/0008-object-detection-only-ai.md). Phase-out implementation is pending in TT-006.
- **Target state (ADR 0008); implementation pending in TT-009.** Object Detection is the only AI feature. The object simulation result will become a detection result (object name, bounding box, confidence and, where supported, category). The exact request/response shape will be defined in TT-009. Simulated results keep `mode: "SIMULATED"` and the disclaimer.
- **Target state (ADR 0010); implementation pending in TT-006.** Subscriptions are monthly only, with manual renewal by repurchase (no auto-renew). The annual plan is disabled, not deleted; its order and subscription history is kept. See [ADR 0010](../adr/0010-monthly-subscription-only.md).
- **Implemented (ADR 0007 + ADR 0018, TT-030, 2026-12-01).** Child learning profiles owned by a Parent account (`/me/children`), every profile requires an ACTIVE subscription and none is ever locked (amended by TT-033, 2026-12-02); optional `child_id` on learning sessions. The child has no login, account or role. See [Child learning profiles](#child-learning-profiles), [ADR 0007](../adr/0007-child-learning-profile.md) and [ADR 0018](../adr/0018-premium-additional-child-profiles.md). Parent account deletion (ADR 0007 Q6) is still not implemented.
- **Implemented (ADR 0019, TT-031, 2026-12-01).** Consultations happen only inside the app, as an in-app text chat session per booking. `meeting_url` can no longer be set and is no longer returned. See [Consultation sessions](#consultation-sessions-in-app-chat) and [ADR 0019](../adr/0019-in-app-only-consultation-sessions.md).
- The camera parent gate ([ADR 0009](../adr/0009-parent-camera-gate.md)) is local to the Android app and adds no endpoint to this contract. `BiometricPrompt` is the primary method and an app PIN is the fallback; they are alternatives, and the gate is separate from account authentication.
- Real Object Detection (TT-014) is a future task. It needs the human's explicit approval of its scope; until then the object endpoint stays a labelled simulation.

## Implementation notes (v1.1, verified against the running backend)

These clarify response shapes and behaviour as implemented. The Android contract tests (`android/app/src/test/.../ApiContractTest.kt`) use JSON captured from the live API.

- `GET /teacher/materials/{id}` returns `{material, files}`; `GET /admin/materials/{id}` returns `{material, files, moderation}`. Teacher material mutations (PATCH, files, submit, withdraw, unpublish) return `{material, files}`.
- Moderation `action` values: `EDITED`, `SUBMITTED`, `WITHDRAWN`, `TEACHER_UNPUBLISHED`, `ADMIN_APPROVED`, `ADMIN_REJECTED`, `ADMIN_UNPUBLISHED`, `ADMIN_REPUBLISHED`. Payment event `source`: `CREATE`, `WEBHOOK`, `STATUS_CHECK`, `CANCEL`.
- `GET /admin/orders/{id}` and `POST /admin/orders/{id}/reconcile` return `{order, payment_events, refunds}`.
- `GET /me/subscription` returns `{"data": null}` when there is no active subscription.
- `POST /bookings/{id}/review` returns the updated Booking (with `review`).
- `GET /notifications/preferences` returns `{items, email_available}`; `PUT` accepts `{items}`.
- `POST /learning/sessions` also accepts `category_code: "GESTURE"` for gesture-simulation sessions. **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work. Simulation responses include `event_recorded` (false when MongoDB is unavailable).
- Plans, categories, learning contents, services lists for teachers, and simulation labels return plain arrays (no `meta`).
- 2026-11-23 (TT-022): `GET /teacher/payouts`, `GET /admin/refunds` and `GET /admin/payouts` are now paginated lists (`{data:[...], meta:{page, page_size, total}}`, `page` default 1, `page_size` default 20 max 100), ordered newest first (`created_at DESC, id DESC`). Before, they returned the full list as a plain array. Filters and teacher scoping are unchanged; a page past the end returns `data: []` with the real `total`.
- `POST /orders` returns 503 `PAYMENT_NOT_CONFIGURED` when Midtrans keys are not set. A repeated call for the same unpaid item returns the existing PENDING order with 200.
- Midtrans webhook: the payload is only a trigger. The applied state always comes from the Get Status API. Responses: 200 `{status:"ok", applied}`; 200 `{status:"ignored"}` when Midtrans does not know the transaction; 403 invalid signature; 404 unknown order; 422 amount mismatch; 503 when the Status API is unreachable (Midtrans retries).
- Payout `mark-processed` recomputes the amount from commissions still `EARNED` (refunded ones are excluded).
- NO_SHOW keeps the consultation commission `PENDING` for 72 hours (dispute window) before it becomes `EARNED`.
- Rate limits: login/register (and, since TT-034, verify-email and its resend) 10 burst then 1 per 6 s per client; refresh/logout 60 burst; failed logins 10 per account then 1 per minute (429 `RATE_LIMITED`). The BFF may send `X-TT-Client-IP` with `X-TT-BFF-Key` (= `BFF_SHARED_SECRET`).
- Streamed files carry `Content-Security-Policy: sandbox` and private files `Cache-Control: private, no-store`.
- 2026-12-01 (TT-030, additive): new `GET/POST /me/children`, `PATCH/DELETE /me/children/{id}` and the `ChildProfile` object; `POST /learning/sessions` accepts optional `child_id`, and every `LearningSession` response now carries `child_id` (null when not linked). New error codes: 402 `CHILD_LIMIT_REACHED`, 409 `CHILD_LOCKED`, 404 `CHILD_NOT_FOUND`, 422 `CHILD_AGE_OUT_OF_RANGE`. Needs migration `0002_child_profiles`: the API refuses to start on a database without it. Requests and sessions without `child_id` are unchanged.
- 2026-12-01 (TT-031, ADR 0019, **breaking for Teacher clients**, approved by the human): consultations happen only in the in-app chat.
  - `POST /teacher/bookings/{id}/accept` takes no body field: the body is empty or `{}`. Any field, including `meeting_url`, is 422 `VALIDATION_ERROR` with that field in `details` (before: `{meeting_url}` was required).
  - `PATCH /teacher/bookings/{id}` accepts only `{teacher_notes?}`; `meeting_url` or any other field is 422.
  - `Booking.meeting_url` is **removed from every Booking response** for every role (Parent, Teacher, Admin), including bookings that had a link stored before: the key is absent, not `null`. Clients must treat it as absent (the Android model already defaults it to `null`). The database column is kept; the API never reads or writes it (the demo-data seed still fills it with `https://example.invalid/demo-*` placeholders, which are never returned).
  - New: the `ConsultationSession` and `ConsultationMessage` objects and the [consultation session endpoints](#consultation-sessions-in-app-chat). New error codes: 409 `BOOKING_NOT_CONFIRMED`, `SESSION_WINDOW_CLOSED`, `SESSION_ENDED`. New notification type `CONSULTATION_SESSION_STARTED` (category `CONSULTATION`).
  - Needs migration `0003_consultation_sessions`: the API refuses to start on a database without it.
  - Affected clients: web (Teacher booking drawer: accept and edit without `meeting_url`; chat panel), Android (no external link; chat screen; contract fixtures whose Booking has a non-null `meeting_url`).
- 2026-12-02 (TT-033, ADR 0018 amendment, business-rule change approved by the human; no shape change, no migration):
  - `POST /me/children` now needs an ACTIVE subscription for **every** profile, including the first: without one it returns 402 `CHILD_LIMIT_REACHED` with `details: {"limit":0,"requires":"SUBSCRIPTION"}` (before: the first profile was free and `limit` was `1`).
  - No locking: `ChildProfile.locked` stays in the shape but is always `false`. `CHILD_LOCKED` (409) is no longer returned by `PATCH /me/children/{id}` or `POST /learning/sessions`; existing profiles stay editable, deletable and usable for sessions after the subscription ends.
  - Affected clients: Android ("Tambah anak" without a subscription goes to the Premium offer; never shows a profile as locked; `CHILD_LOCKED` handling becomes dead code). Web does not use these routes.

- 2026-12-10 (TT-048, ADR 0025, additive, approved by the human): in-app Video Call. New `POST /consultation-sessions/{id}/video`, `ConsultationVideo` object, error codes 409 `VIDEO_NOT_AVAILABLE`, 503 `VIDEO_NOT_CONFIGURED`, 503 `VIDEO_UNAVAILABLE`; `/health/ready` and `/admin/integrations` report `video`. Documented the existing `Service.channel` and availability `channel`/`specific_date` (migration 0006; were missing here). No migration.
- 2026-12-02 (TT-034, **breaking for Parent registration**, approved by the human): email verification, password policy, phone format. See [Email verification and account rules (TT-034)](#email-verification-and-account-rules-tt-034).
  - `POST /auth/register/parent` no longer returns tokens: 201 `{user, verification_required: true, email_sent}`. Without an email provider it returns 503 `EMAIL_NOT_CONFIGURED` and creates nothing.
  - New `POST /auth/verify-email` (`{email, code, password}`, returns `{user, tokens}`) and `POST /auth/verify-email/resend` (always 202).
  - `POST /auth/login` returns 403 `EMAIL_NOT_VERIFIED` for an unverified Parent with the correct password.
  - New password policy on `register/parent`, `register/teacher` and `POST /me/password` (not on login; existing passwords stay valid).
  - `phone` is validated and normalised to `+628…` on register and `PATCH /me`; `PATCH /me` with `phone: ""` now removes the phone (before: stored `""`).
  - Optional `language` (`id`|`en`, default `id`) on both register bodies; it is stored on the user and selects the email language.
  - `/health/ready` gains `email: "configured"|"not_configured"`; `/admin/integrations` `email.configured` now reports the real SMTP state (before: always `false`).
  - New error codes: 403 `EMAIL_NOT_VERIFIED`, 410 `CODE_EXPIRED`, 422 `INVALID_CODE`, 503 `EMAIL_NOT_CONFIGURED`.
  - Needs migration `0004_email_verification`: the API refuses to start on a database without it.
  - Affected clients: Android (register → verify screen; login → `EMAIL_NOT_VERIFIED` → verify screen; contract fixtures for the register response), web (Teacher register and password-change forms follow the policy; the BFF blocks `auth/*` on the proxy, so the verify routes are Android-only).

Base URL: `{API_BASE_URL}/api/v1`. JSON, UTF-8. Times are RFC 3339 UTC. Money is integer IDR (`int64`, no decimals). IDs are UUID strings.

## Conventions

Success: `{"data": <object|array>, "meta": {"page":1,"page_size":20,"total":134}}` (`meta` only on lists).
Error: `{"error": {"code": "VALIDATION_ERROR", "message": "human readable", "details": {"field": "reason"}}}`.

| HTTP | code | When |
|---|---|---|
| 400 | BAD_REQUEST | malformed JSON / params |
| 401 | UNAUTHENTICATED | missing/invalid/expired access token (`TOKEN_EXPIRED` when expired) |
| 402 | CHILD_LIMIT_REACHED | creating any child profile needs an ACTIVE subscription (`details: {"limit":0,"requires":"SUBSCRIPTION"}`, TT-033) |
| 403 | FORBIDDEN | wrong role, not owner, account suspended (`ACCOUNT_SUSPENDED`), teacher not verified (`TEACHER_NOT_VERIFIED`), Parent email not verified at login (`EMAIL_NOT_VERIFIED`, TT-034) |
| 404 | NOT_FOUND | missing or not visible to caller (`CHILD_NOT_FOUND` for a session `child_id`) |
| 409 | CONFLICT | state conflict: `INVALID_TRANSITION`, `SLOT_UNAVAILABLE`, `ALREADY_OWNED`, `EMAIL_TAKEN`, `SIMULATION_DISABLED`, `LAST_ADMIN`, `BOOKING_NOT_CONFIRMED`, `SESSION_WINDOW_CLOSED`, `SESSION_ENDED`, `VIDEO_NOT_AVAILABLE` |
| 410 | CODE_EXPIRED | email verification code expired, attempts exhausted or none pending (TT-034) |
| 413 | FILE_TOO_LARGE | upload limit |
| 415 | UNSUPPORTED_FILE_TYPE | upload type |
| 422 | VALIDATION_ERROR | field validation (`details` per field); `CHILD_AGE_OUT_OF_RANGE` for a child birth year outside the creation range; `BOOKING_TOO_FAR` (TT-032) for a booking/reschedule `start_at` beyond the [booking limit](#booking-limit-tt-032), `details: {"max_date":"YYYY-MM-DD"}`; `INVALID_CODE` (TT-034) for a wrong email verification code (`details: {"attempts_left":"N"}` when the account has a pending code) |
| 429 | RATE_LIMITED | too many requests |
| 502 | PAYMENT_PROVIDER_ERROR | Midtrans unreachable/rejected |
| 503 | SERVICE_UNAVAILABLE | dependency down (e.g. MongoDB for learning sessions); `EMAIL_NOT_CONFIGURED` (TT-034) for Parent registration or a resend without an SMTP provider; `VIDEO_NOT_CONFIGURED` / `VIDEO_UNAVAILABLE` (TT-048) for video calls |

Lists accept `page` (default 1), `page_size` (default 20, max 100), and where noted `q`, `sort`, filters.
Auth header: `Authorization: Bearer <access_token>`. "Auth" column: `-` public, `any` any logged-in role, else the required role.

## Enums

- Role: `PARENT`, `TEACHER`, `ADMIN`. User status: `ACTIVE`, `SUSPENDED`.
- Teacher verification: `PENDING`, `VERIFIED`, `REJECTED`.
- Category type: `MARKETPLACE`, `LEARNING`. Learning category codes: `NUMBER`, `LETTER`, `VOCABULARY`, `OBJECT`.
- Material status: `DRAFT`, `PENDING`, `APPROVED`, `REJECTED`, `UNPUBLISHED`. Material type: `PDF`, `VIDEO`, `AUDIO`, `IMAGE`, `WORKSHEET`. Language: `id`, `en`. File kind: `MAIN`, `PREVIEW`, `COVER`.
- Order type: `MATERIAL`, `SUBSCRIPTION`, `CONSULTATION`. Order/payment status: `PENDING`, `PAID`, `FAILED`, `EXPIRED`, `CANCELLED`, `REFUNDED`.
- Subscription status: `ACTIVE`, `EXPIRED`, `CANCELLED`.
- Booking status: `PENDING_PAYMENT`, `WAITING_CONFIRMATION`, `CONFIRMED`, `REJECTED`, `CANCELLED`, `COMPLETED`, `NO_SHOW`, `EXPIRED`.
- Consultation session status: `ACTIVE`, `ENDED`. `started_by` / `sender_role`: `PARENT`, `TEACHER`. Session `end_reason`: `LEFT_APP`, `ENDED_BY_PARENT`, `ENDED_BY_TEACHER`, `HEARTBEAT_TIMEOUT`, `BOOKING_ENDED`.
- Refund status: `REQUESTED`, `APPROVED`, `REJECTED`, `COMPLETED`.
- Commission status: `PENDING`, `EARNED`, `PAID_OUT`, `VOID`. Payout status: `PENDING`, `PROCESSED_SIMULATED`, `REJECTED`.
- Report target: `MATERIAL`, `BOOKING`, `USER`, `SIMULATION`. Report status: `OPEN`, `RESOLVED`, `DISMISSED`.
- Notification category: `PAYMENT`, `CONSULTATION`, `MATERIAL`, `ACCOUNT`, `EARNINGS`, `ADMIN`, `ANNOUNCEMENT`.

## Core objects

```jsonc
User          { "id", "name", "email", "phone", "role", "status", "language", "created_at" }
Tokens        { "access_token", "refresh_token", "token_type": "Bearer", "expires_in": 900 }
TeacherProfile{ "user_id", "name", "bio", "expertise": [""], "languages": [""], "qualifications",
                "photo_url", "verification_status", "verified_at", "rejection_reason",
                "rating_avg", "rating_count" }
Category      { "id", "type", "code", "name", "slug", "sort_order", "is_active" }
LearningContent { "id", "category_code", "key", "display", "quantity", "emoji", "image_url",
                "word_id", "word_en", "sentence_id", "sentence_en", "audio_text_id", "audio_text_en",
                "sort_order", "is_active" }
Material      { "id", "teacher": {"id","name","photo_url"}, "category": Category, "title", "description",
                "language", "material_type", "price", "subscription_eligible", "status", "featured",
                "cover_url", "has_preview", "rejection_reason", "sales_count", "created_at", "updated_at",
                "access": {"owned": bool, "via_subscription": bool, "can_download": bool} }   // access only for authenticated parent
MaterialFile  { "id", "kind", "original_name", "mime_type", "size_bytes", "created_at" }
Plan          { "id", "name", "description", "price", "duration_days", "benefits": [""], "is_active",
                "access": "MATERIALS"|"AI"|"ALL" }   // ADR 0024: what the plan opens
Access        { "materials": bool, "ai": bool, "ai_source": "SUBSCRIPTION"|"TRIAL"|null,
                "ai_trial_ends_at": ts|null, "ai_trial_available": bool, "subscriptions": [Subscription] }
Order         { "id", "order_code", "type", "status", "total_amount", "currency": "IDR",
                "items": [{ "item_type", "title", "unit_price", "quantity", "material_id", "plan_id", "booking_id" }],
                "payment": Payment, "expires_at", "paid_at", "created_at", "updated_at" }
Payment       { "provider": "MIDTRANS", "status", "snap_token", "redirect_url", "payment_type",
                "client_key", "is_production" }      // snap_token/redirect_url only while PENDING and only to the owner
Subscription  { "id", "plan": Plan, "status", "starts_at", "ends_at", "order_id", "created_at" }
Service       { "id", "teacher_id", "title", "description", "duration_minutes", "price", "channel": "CHAT|VIDEO_CALL|BOTH", "is_active", "is_suspended" }
ConsultationVideo { "url", "room", "token", "expires_at" }
Slot          { "start_at", "end_at" }
Booking       { "id", "service": Service, "teacher": {"id","name","photo_url"}, "parent": {"id","name"},
                "start_at", "end_at", "status", "topic_note", "teacher_notes",
                "cancel_reason", "hold_expires_at", "order_id", "review": Review|null, "created_at" }   // no meeting_url since TT-031 (ADR 0019)
ConsultationSession { "id", "booking_id", "status": "ACTIVE|ENDED", "started_by": "PARENT|TEACHER", "started_at",
                "ended_at": "time|null", "end_reason": "string|null", "parent_joined_at": "time|null",
                "teacher_joined_at": "time|null", "closes_at" }        // closes_at = the booking end_at when the session started
ConsultationMessage { "id", "session_id", "seq": int64, "sender_role": "PARENT|TEACHER", "body", "created_at" }
Review        { "id", "booking_id", "rating", "comment", "parent_name", "created_at" }
Notification  { "id", "type", "category", "title", "body", "deep_link", "data": {}, "read_at", "created_at" }
ChildProfile  { "id", "nickname", "birth_year", "learning_needs": [""], "estimated_age", "age_notice": bool,
                "locked": false, "created_at", "updated_at" }   // locked is always false since TT-033
LearningSession { "id", "child_id": "uuid|null", "category_codes": [""], "activities_attempted", "activities_completed",
                "simulated_events", "started_at", "ended_at", "duration_seconds" }
SimulationResult { "mode": "SIMULATED", "kind": "GESTURE|OBJECT", "label", "finger_count",
                "content": LearningContent, "disclaimer": "Hasil ini adalah simulasi, bukan prediksi AI sungguhan." }
```

- `Plan.duration_days`: **Target state (ADR 0010); implementation pending in TT-006.** Only monthly plans are sellable; the annual plan is disabled, not deleted. Today any duration is accepted and the seeded annual plan is still active.
- `SimulationResult`: `kind: "GESTURE"` and `finger_count` are **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work. **Target state (ADR 0008); implementation pending in TT-009.** The `OBJECT` result will become a detection result (object name, bounding box, confidence, category where supported); the exact field names will be defined in TT-009. Until then the shape above is what the backend returns.

`deep_link` is a role-specific route string. Android: `orders/{id}`, `bookings/{id}`, `materials/{id}`, `library`, `subscription`, `notifications`. Web: `/teacher/...` or `/admin/...` paths.

## Health

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | /health | - | `{"status":"ok"}` liveness |
| GET | /health/ready | - | `{"postgres":"up","redis":"up|down","mongo":"up|down","midtrans":"configured|not_configured","fcm":"configured|not_configured","email":"configured|not_configured"}` (`email` added in TT-034); 503 if postgres down |

## Auth and account

| Method | Path | Auth | Body → Response |
|---|---|---|---|
| POST | /auth/register/parent | - | TT-034: `{name(2-100), email, password(policy), phone?, language?("id"\|"en")}` → 201 `{user, verification_required: true, email_sent: bool}`, **no tokens**; the code is emailed (`email_sent: false` = the send failed, resend allowed at once); 503 EMAIL_NOT_CONFIGURED (nothing created); 409 EMAIL_TAKEN for a verified, suspended or non-Parent account (an ACTIVE unverified Parent with that email is overwritten, see TT-034); 422 field `password` / `phone`. See [TT-034](#email-verification-and-account-rules-tt-034) |
| POST | /auth/register/teacher | - | `{name, email, password(policy), phone?, language?, bio?, expertise?[]}` → 201 `{user, tokens, teacher_profile}` (verification PENDING, Admins notified; no email verification) |
| POST | /auth/verify-email | - | TT-034: `{email, code, password}` → `{user, tokens}`; 422 INVALID_CODE; 410 CODE_EXPIRED; rate limited |
| POST | /auth/verify-email/resend | - | TT-034: `{email}` → 202 `{accepted: true, resend_after_seconds: 60}` always; 503 EMAIL_NOT_CONFIGURED; rate limited |
| POST | /auth/login | - | `{email, password}` → `{user, tokens}`; 401 INVALID_CREDENTIALS; 403 ACCOUNT_SUSPENDED; 403 EMAIL_NOT_VERIFIED (unverified Parent, correct password, TT-034); rate limited |
| POST | /auth/refresh | - | `{refresh_token}` → `{tokens}` (rotated; old token invalid) |
| POST | /auth/logout | - | `{refresh_token, device_token?}` → 204 (revokes refresh token, removes device token) |
| GET | /me | any | → `{user, teacher_profile?}` |
| PATCH | /me | any | `{name?, phone?, language?("id"|"en")}` → `{user}`. TT-034: `phone` validated and normalised to `+628…`, `""` removes it; 422 field `phone` |
| POST | /me/password | any | `{current_password, new_password(policy)}` → 204; revokes all refresh tokens and existing access tokens; 422 field `new_password` (policy, TT-034) or `current_password` |

## Email verification and account rules (TT-034)

Implemented in TT-034 (2026-12-02). Parent accounts verify their email address with a 6-digit code before they get tokens. Teachers are not verified by email in this task. Admins are created only by the seed command.

**Email provider.** SMTP, configured only by environment variables: `SMTP_HOST`, `SMTP_PORT` (465 = implicit TLS, any other port must offer STARTTLS), `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM`. When `SMTP_HOST` is set, `SMTP_PORT` and `SMTP_FROM` are required. Without `SMTP_HOST` email is not configured:
- `POST /auth/register/parent` and `POST /auth/verify-email/resend` return 503 `EMAIL_NOT_CONFIGURED`;
- `POST /auth/verify-email` still accepts codes that were already sent.

The email is sent after the database commit, in the user's `language` (`id` default, `en`), as plain text plus HTML. The code is valid for 15 minutes.

**Flow (Android).**
1. `POST /auth/register/parent` returns 201 without tokens.
2. The verify screen calls `POST /auth/verify-email` with the email, the emailed code and the **password the user chose at registration** (or typed at login), and gets `{user, tokens}`. The client must keep the password in memory between the register/login screen and the verify screen; it never stores it.
3. "Kirim ulang" calls `POST /auth/verify-email/resend`; the client shows a 60 s countdown.
4. A later `POST /auth/login` for an unverified Parent returns 403 `EMAIL_NOT_VERIFIED`; the client opens the verify screen (and may call resend).

| Method | Path | Auth | Body → Response |
|---|---|---|---|
| POST | /auth/verify-email | - | `{email, code, password}` → 200 `{user, tokens}` (tokens issued like login). Rate limited like login |
| POST | /auth/verify-email/resend | - | `{email}` → **202** `{"data":{"accepted":true,"resend_after_seconds":60}}`. Rate limited like login |

`POST /auth/verify-email`:
- `code` must be exactly 6 ASCII digits (surrounding spaces are trimmed). Otherwise 422 `VALIDATION_ERROR`, `details: {"code":"Kode harus 6 digit angka."}`; no attempt is used.
- `password` is required (422 `VALIDATION_ERROR` `details.password` = `wajib diisi` when absent, max 200). It is checked against the account's current password; the policy is not applied here.
- Success (correct code **and** correct password): the user is marked verified and the code is deleted. → 200 `{user, tokens}`.
- Wrong code **or wrong password** (review M-1; indistinguishable, both use one attempt): 422 `INVALID_CODE`, message `Kode verifikasi salah.`, `details: {"attempts_left":"N"}` (a string, like every `details` value). `N` goes 4, 3, 2, 1, 0.
- Expired code (15 min), 5 wrong attempts already made (the 6th call, even with the right code), or no pending code: 410 `CODE_EXPIRED`, message `Kode verifikasi sudah tidak berlaku. Minta kode baru.`, no details. The client offers a resend.
- Unknown email, an already verified account, or a non-Parent account: 422 `INVALID_CODE`, message `Kode verifikasi salah.`, **without** `details`.
- Correct code and password on a suspended account: the email is marked verified, but the response is 403 `ACCOUNT_SUSPENDED` with no tokens.

`POST /auth/verify-email/resend`:
- The response is uniform: the same 202 body for an unknown email, a verified account, a Teacher, a cooldown and an exhausted hourly limit. It never reveals whether the account exists. `retry_after_seconds` is not returned. The client keeps its own 60 s countdown, and after 5 sends in an hour no new email arrives until the hour has passed.
- A new code is sent only to an ACTIVE, unverified Parent, at most once per 60 s and at most 5 times per rolling hour per account. The registration send counts as the first. Limits are enforced in PostgreSQL.
- A new code replaces the old one and resets the 5 attempts and the 15 min expiry.
- If the SMTP send fails, the send is given back, so an immediate resend is allowed.

**Re-registration of an unverified Parent (review M-1).** `POST /auth/register/parent` for an email whose account is an ACTIVE Parent that has **not** verified its email does not return 409. Instead, in one transaction with the user row locked:
- the account's name, password, phone and language are overwritten, and existing tokens are revoked;
- the old code is invalidated;
- a new verification starts.

The response is the same 201 `{user, verification_required: true, email_sent}` with the same user `id`.

The new code follows the account's send limits (60 s cooldown, 5 per hour). Inside a limit no email is sent (`email_sent: false`) and the old code is dead (verify answers 410 `CODE_EXPIRED`), so the client offers a resend once the countdown ends.

A verified account, a suspended account or a non-Parent account still gets 409 `EMAIL_TAKEN`.

The point: whoever registers an address they do not own cannot block the real owner, and cannot hand them an account with a password the squatter knows, because verification requires the current password.

**Login.** Checks run in this order:
1. Password: a wrong password is the normal 401 `INVALID_CREDENTIALS`.
2. Suspension: 403 `ACCOUNT_SUSPENDED`.
3. Verification: an unverified Parent gets 403 `EMAIL_NOT_VERIFIED`, message `Email belum diverifikasi. Masukkan kode yang dikirim ke email Anda.`, and no tokens. Existing accounts (backfilled by migration 0004) and seeded accounts are verified.

**Password policy.** Applies to `register/parent`, `register/teacher` (field `password`) and `POST /me/password` (field `new_password`); not to login. Existing passwords stay valid for login.
- 10–72 bytes (UTF-8).
- At least one lowercase letter (Unicode lowercase), one uppercase letter (Unicode uppercase), one digit, and one symbol. A symbol is any character that is not a letter, a digit or whitespace. A space is allowed but is not a symbol.
- Must not contain the email local part (the part before `@`), case-insensitive, when that part has at least 3 characters.

Failures are 422 `VALIDATION_ERROR` with one entry in `details` under `password` (register) or `new_password` (`/me/password`). The first failing rule wins, in this order:

| Rule | Exact message |
|---|---|
| < 10 bytes | `Kata sandi minimal 10 karakter.` |
| > 72 bytes | `Kata sandi maksimal 72 karakter.` |
| missing classes | `Kata sandi harus memuat huruf kecil, huruf besar, angka, dan simbol. Belum ada: <list>.` |
| contains email local part | `Kata sandi tidak boleh memuat nama email Anda.` |

`<list>` names the missing classes in this order: `huruf kecil`, `huruf besar`, `angka`, `simbol (misalnya ! @ # ?)`. They are joined as "a, b dan c", for example `Belum ada: huruf besar dan simbol (misalnya ! @ # ?).`

For `/me/password` the policy is checked before the current password. A weak new password is therefore reported even when `current_password` is wrong.

**Phone** (`register/parent`, `register/teacher`, `PATCH /me`).
- Accepted forms: Indonesian mobile `08…`, `628…` or `+628…`. Spaces, `-`, `.`, `(` and `)` are ignored.
- In the `08…` form the number has 10–13 digits, i.e. 9–12 digits after `+62`, starting with `8`.
- Stored and returned normalised as `+628…`, for example `0812-3456-7890` becomes `+6281234567890`.
- The phone is optional: absent or `""` on register means no phone. On `PATCH /me`, absent leaves it unchanged and `""` removes it (`phone: null`).
- Invalid: 422 `VALIDATION_ERROR`, `details: {"phone":"Nomor HP tidak valid. Gunakan nomor seluler Indonesia, misalnya 081234567890 atau +6281234567890."}`. The raw value is still limited to 20 characters before normalisation (`maksimal 20`).

## Child learning profiles

Implemented in TT-030 (ADR 0007, ADR 0018); limit and lock rules changed in TT-033 (ADR 0018 amendment). A profile is data owned by one Parent, not a user: no login, credentials, tokens or role (roles stay `PARENT`, `TEACHER`, `ADMIN`). It holds only a nickname, the birth year (never a full date of birth) and learning needs; no photo. Suspended Parents cannot reach their profiles (every request of a suspended account is refused).

| Method | Path | Auth | Body → Response |
|---|---|---|---|
| GET | /me/children | PARENT | → `{data: ChildProfile[]}` (plain array, no `meta`), oldest first (`created_at`, then `id`) |
| POST | /me/children | PARENT | `{nickname, birth_year, learning_needs?}` → 201 ChildProfile; 402 `CHILD_LIMIT_REACHED`; 422 `CHILD_AGE_OUT_OF_RANGE` or `VALIDATION_ERROR` |
| PATCH | /me/children/{id} | PARENT | `{nickname?, birth_year?, learning_needs?}` → ChildProfile; 404 `NOT_FOUND`; 422 as on create. Works with or without a subscription |
| DELETE | /me/children/{id} | PARENT | → 204 (with or without a subscription); deletes the child's learning events and sessions first, then the profile; 503 `SERVICE_UNAVAILABLE` when the learning store (MongoDB) is unavailable, fails or takes more than 5 s. After a 503 the **profile is kept**, but part of its learning data may already be deleted. Retry the DELETE: it is safe and finishes the job. 404 `NOT_FOUND` |

Fields and rules:
- `estimated_age` = the server's current calendar year − `birth_year`. It is an estimate only (it can be off by up to a year).
- `age_notice` = `estimated_age >= 8`. The profile is kept and stays editable; the app shows a notice (ADR 0007 Q1).
- `locked` is always `false` (TT-033). It is kept only for client compatibility: profiles are never locked, and `CHILD_LOCKED` is no longer returned. When the subscription ends, every existing profile stays readable, editable, deletable and usable for learning sessions; only creating new profiles is refused.
- Body: a JSON object with only the fields above. Any other field (for example `photo` or `date_of_birth`) is 422 `VALIDATION_ERROR` with that field in `details`.
- `nickname` is trimmed and must be 1–40 characters.
- `learning_needs` has at most 10 items; each is trimmed and must be 1–60 characters; exact duplicates (after trimming) are removed, keeping the first. On `PATCH`, `[]` clears the list; omitted or `null` leaves it unchanged.
- `birth_year` (integer): on create the estimated age must be 0–7, otherwise 422 `CHILD_AGE_OUT_OF_RANGE` (`details.birth_year`). On `PATCH` the range applies only when `birth_year` changes; an unchanged birth year of an older profile does not block other edits.
- Limit (ADR 0018 amendment, TT-033): there is no free profile. When the Parent has no ACTIVE subscription (status `ACTIVE`, `starts_at <= now < ends_at`), `POST` returns 402 `CHILD_LIMIT_REACHED` with `details: {"limit": 0, "requires": "SUBSCRIPTION"}`, also for the first profile. With an ACTIVE subscription the number of profiles is unlimited. Here `limit` is a number, unlike the string-valued field details of `VALIDATION_ERROR`. The check and the insert run in one transaction with the Parent's `users` row locked `FOR UPDATE`, so parallel requests are serialised. The subscription state is read from PostgreSQL; a pending or failed order never opens the limit.
- Ownership: another Parent's profile id, a missing id or a malformed id returns 404 `NOT_FOUND` on `PATCH` and `DELETE`; `GET` lists only the caller's profiles. `TEACHER` and `ADMIN` get 403 on every route.
- Not implemented: Parent account deletion (ADR 0007 Q6). There is no account-deletion endpoint today.

## Learning content and simulation

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | /learning/categories | - | LEARNING categories (active), cached |
| GET | /learning/contents | - | `?category=NUMBER|LETTER|VOCABULARY|OBJECT` → LearningContent[] (active, sorted), cached |
| GET | /simulation/config | PARENT | `{mode:"SIMULATED", gesture_enabled, object_enabled, gesture_labels:[{label, content}], object_labels:[{label, content}], disclaimer}` |
| POST | /simulation/gesture | PARENT | `{selected_label:"0".."5", session_id?}` → SimulationResult; 409 SIMULATION_DISABLED; 422 unknown label |
| POST | /simulation/object | PARENT | `{selected_label:"apple", session_id?}` → SimulationResult |
| POST | /learning/sessions | PARENT | `{category_code, child_id?}` → 201 LearningSession; `child_id` must be one of the caller's child profiles (404 `CHILD_NOT_FOUND`); no subscription is needed to use an existing profile (TT-033) |
| POST | /learning/sessions/{id}/events | PARENT | `{type:"ITEM_VIEWED"|"ITEM_COMPLETED"|"AUDIO_PLAYED", content_id?, category_code?}` → 204 |
| POST | /learning/sessions/{id}/complete | PARENT | → LearningSession (idempotent) |
| GET | /learning/sessions | PARENT | own sessions, newest first |
| GET | /learning/sessions/{id} | PARENT | own only (404 otherwise) |

Simulation results with `session_id` are recorded as `SIMULATION_RESULT` events. Learning session endpoints return 503 when MongoDB is unavailable.

- `POST /simulation/gesture`, the `gesture_enabled` and `gesture_labels` fields of `/simulation/config`, and `category_code: "GESTURE"` on sessions: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work.
- `POST /simulation/object` stays (simulated and labelled as simulation). **Target state (ADR 0008); implementation pending in TT-009.** Its response will become a detection result; the contract will be defined in TT-009.
- **Implemented (ADR 0007 O8, ADR 0018, TT-030).** `child_id` optionally links a session to one child profile. It is checked against the authenticated Parent when the session is created (no lock check since TT-033), stored with the session in MongoDB (by id only), and returned by `POST /learning/sessions`, `GET /learning/sessions`, `GET /learning/sessions/{id}` and `POST /learning/sessions/{id}/complete` (`null` when not linked). Sessions without `child_id` work as before. There is no server-side filter by child; filter `GET /learning/sessions` on the client. Deleting a child profile deletes its linked sessions and their events (ADR 0007 Q3). `POST /learning/sessions/{id}/events` answers 404 when the session does not exist, is not the caller's, has ended, or was deleted while the event was being written (a child deletion running at the same time). Parent account deletion is not implemented. Only genuinely anonymous aggregates may be kept; none exist today.

## Catalog (public)

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | /categories | - | `?type=MARKETPLACE` |
| GET | /materials | optional | APPROVED only. `q, category_id, teacher_id, subscription_eligible, min_price, max_price, sort=newest|price_asc|price_desc|popular, featured` |
| GET | /materials/{id} | optional | APPROVED for public; owner teacher/admin see any status; includes `access` for parent |
| GET | /materials/{id}/preview | - | streams PREVIEW file of an APPROVED material; 404 if none |
| GET | /materials/{id}/download | any | streams MAIN file. Parent: entitlement (any material status, so a single-purchase buyer keeps access after an unpublish) or (active subscription and `subscription_eligible` and status `APPROVED`, so subscribers lose access when it is unpublished). Teacher: owner. Admin: always. Else 403 |
| GET | /teachers | - | VERIFIED teachers, `q, expertise` |
| GET | /teachers/{id} | - | `{profile, services: Service[] (active), rating_avg, rating_count}` |
| GET | /teachers/{id}/reviews | - | paginated Review[] |
| GET | /teachers/{id}/slots | - | `?service_id&from=YYYY-MM-DD&days=1..14` → Slot[] free slots (Asia/Jakarta), authoritative DB read, not cached. TT-032: never returns a slot after the [booking limit](#booking-limit-tt-032); a `from` beyond the limit returns `[]` (200, not an error); `days` outside 1..14 is still 422 |
| GET | /subscription-plans | - | active plans, cached, ordered by price then MATERIALS, AI, ALL. Reference seed (ADR 0024): "Pustaka Ceria" (MATERIALS, 49 000), "Main Ajaib" (AI, 49 000), "Tumbuh Lengkap" (ALL, 89 000), 30 days each. **Target state (ADR 0010); implementation pending in TT-006.** Only the monthly plan is listed; today the annual plan is still returned |
| GET | /files/public/{key} | - | cover images and teacher photos |

## Parent commerce

| Method | Path | Auth | Notes |
|---|---|---|---|
| POST | /orders | PARENT | `{type:"MATERIAL", material_id}` / `{type:"SUBSCRIPTION", plan_id}` / `{type:"CONSULTATION", booking_id}` → 201 Order with Payment. Price from DB. 409 ALREADY_OWNED, 409 when booking not PENDING_PAYMENT or hold expired. Re-calling for the same unpaid booking/material returns the existing PENDING order. `SUBSCRIPTION`: **Target state (ADR 0010); implementation pending in TT-006.** Monthly plans only; renewal is a manual repurchase |
| GET | /orders/{id} | PARENT | own order |
| POST | /orders/{id}/refresh-status | PARENT | server queries Midtrans Status API, applies the same state machine → Order |
| POST | /orders/{id}/cancel | PARENT | PENDING only; cancels at Midtrans then locally → Order |
| POST | /orders/{id}/refund-request | PARENT | PAID only, `{reason}` → 201 Refund |
| GET | /me/orders | PARENT | `?status&type` |
| GET | /me/library | PARENT | `[{material, source:"PURCHASE"|"SUBSCRIPTION", granted_at}]` |
| GET | /me/subscription | PARENT | current ACTIVE Subscription (latest end, any plan) or `null`. Use `/me/access` to see what is open |
| GET | /me/subscriptions | PARENT | history |
| GET | /me/access | PARENT | Access (ADR 0024), from PostgreSQL, `no-store`. `materials`: an active MATERIALS or ALL plan opens subscription materials. `ai`: an active AI or ALL plan, or a running trial, opens the interactive features (Tebak Benda camera, Benda Kesayanganku, Gerak & Joget, Menggambar Ajaib); these run on the device, so the app enforces the gate with this answer |
| POST | /me/ai-trial | PARENT | starts the one free 3-day AI trial and returns Access. 409 `TRIAL_USED` when it was started before (also after it ended) |
| POST | /payments/midtrans/notification | - (signature) | Midtrans HTTP notification. 200 on processed/duplicate, 403 invalid signature, 404 unknown order, 422 amount mismatch |

## Consultations (Parent)

| Method | Path | Auth | Notes |
|---|---|---|---|
| POST | /bookings | PARENT | `{service_id, start_at, topic_note?(≤500)}` → 201 Booking `PENDING_PAYMENT` with `hold_expires_at`; 409 SLOT_UNAVAILABLE; 422 `BOOKING_TOO_FAR` beyond the [booking limit](#booking-limit-tt-032) (checked before any hold or insert) |
| GET | /me/bookings | PARENT | `?status&scope=upcoming|past` |
| GET | /bookings/{id} | PARENT/TEACHER/ADMIN | parent owner, teacher owner, admin |
| POST | /bookings/{id}/cancel | PARENT | `{reason}`; allowed ≥24h before start for WAITING_CONFIRMATION/CONFIRMED (creates refund REQUESTED if paid); PENDING_PAYMENT any time |
| POST | /bookings/{id}/reschedule | PARENT | `{start_at}` ≥24h before current start; WAITING_CONFIRMATION/CONFIRMED only; 422 `BOOKING_TOO_FAR` beyond the [booking limit](#booking-limit-tt-032) |
| POST | /bookings/{id}/review | PARENT | `{rating 1-5, comment?}` COMPLETED only, once |
| POST | /bookings/{id}/sessions | PARENT | start or join the in-app chat session, see [Consultation sessions](#consultation-sessions-in-app-chat) |
| GET | /bookings/{id}/sessions | PARENT | the booking's sessions, newest first |

### Booking limit (TT-032)

Consultations can be booked at most 1 calendar month ahead (human decision 2026-12-02, enforced by the backend).

- `max_date` = the Asia/Jakarta date of the server's now plus 1 calendar month, clamped to the last day of that month (Jan 31 → Feb 28, or Feb 29 in a leap year; Mar 31 → Apr 30).
- A slot is allowed when its Asia/Jakarta start date is on or before `max_date` (inclusive). The earliest bound is unchanged (start ≥ now + 2 h).
- `POST /bookings`, `POST /bookings/{id}/reschedule` and `POST /teacher/bookings/{id}/reschedule` refuse a later `start_at` with 422:
  `{"error":{"code":"BOOKING_TOO_FAR","message":"Jadwal hanya bisa dipesan paling lambat 1 bulan ke depan (sampai 2027-01-02).","details":{"max_date":"2027-01-02"}}}`.
  Create checks this before any hold, insert or order; reschedule checks it after ownership (404) and status/24 h rules, before any write.
- `GET /teachers/{id}/slots` omits slots after `max_date`; clients can show a calendar from today to `max_date` and mark days that have slots.

## Teacher

| Method | Path | Notes |
|---|---|---|
| GET | /teacher/dashboard | `{published_materials, pending_materials, sales_count, gross_sales, net_earnings, upcoming_bookings, recent_activity:[{type,title,created_at}]}` |
| GET/PUT | /teacher/profile | PUT `{bio, expertise[], languages[], qualifications}` |
| POST | /teacher/profile/photo | multipart `file` (jpeg/png/webp ≤2MB) |
| POST | /teacher/verification | multipart `note`, `document?` (pdf/jpeg/png ≤5MB). Allowed when REJECTED (resubmit) → PENDING |
| GET | /teacher/materials | `?status&q` |
| POST | /teacher/materials | `{title(3-150), description(≤5000), category_id, language, material_type, price(0..10,000,000), subscription_eligible}` → DRAFT |
| GET/PATCH/DELETE | /teacher/materials/{id} | PATCH allowed in DRAFT/REJECTED/UNPUBLISHED; DELETE only DRAFT without sales |
| POST | /teacher/materials/{id}/files | multipart `kind`, `file`. MAIN: pdf/mp4/mp3/jpeg/png ≤50MB; PREVIEW same types ≤10MB; COVER jpeg/png/webp ≤2MB. Replaces existing file of same kind |
| DELETE | /teacher/materials/{id}/files/{fileId} | editable statuses only |
| GET | /teacher/materials/{id}/files/{fileId}/content | owner stream |
| POST | /teacher/materials/{id}/submit | DRAFT/REJECTED/UNPUBLISHED → PENDING; requires VERIFIED and a MAIN file |
| POST | /teacher/materials/{id}/withdraw | PENDING → DRAFT |
| POST | /teacher/materials/{id}/unpublish | APPROVED → UNPUBLISHED |
| GET | /teacher/materials/{id}/moderation | history `[{action, from_status, to_status, reason, actor_name, created_at}]` |
| GET/POST | /teacher/services | POST `{title, description, duration_minutes(15-180), price, channel?}`; `channel` is `CHAT` (default), `VIDEO_CALL` or `BOTH` (migration 0006); requires VERIFIED |
| PATCH | /teacher/services/{id} | partial update incl. `channel` and `is_active` |
| GET/PUT | /teacher/availability | PUT `{rules:[{weekday 0-6 (0=Sunday), specific_date? "YYYY-MM-DD", start_time "HH:MM", end_time "HH:MM", channel? CHAT\|VIDEO_CALL\|BOTH (default BOTH)}]}` replaces all; timezone Asia/Jakarta. Rules of one day (or date) never overlap, whatever their channel (422). A service only gets slots from rules whose channel matches its own (`BOTH` matches both) |
| GET | /teacher/bookings | `?status&scope=upcoming|past` |
| GET | /teacher/bookings/{id} | owner |
| POST | /teacher/bookings/{id}/accept | empty body or `{}`; WAITING_CONFIRMATION → CONFIRMED. Any field (including `meeting_url`) → 422 |
| POST | /teacher/bookings/{id}/reject | `{reason}` WAITING_CONFIRMATION → REJECTED (+ refund REQUESTED) |
| POST | /teacher/bookings/{id}/cancel | `{reason}` CONFIRMED → CANCELLED (+ refund REQUESTED) |
| POST | /teacher/bookings/{id}/reschedule | `{start_at}` CONFIRMED/WAITING_CONFIRMATION; 422 `BOOKING_TOO_FAR` beyond the [booking limit](#booking-limit-tt-032) |
| POST | /teacher/bookings/{id}/complete | `{teacher_notes?}` CONFIRMED and started → COMPLETED (commission EARNED) |
| POST | /teacher/bookings/{id}/no-show | CONFIRMED and ended → NO_SHOW (commission EARNED) |
| PATCH | /teacher/bookings/{id} | `{teacher_notes?(≤2000)}` only; any other field (including `meeting_url`) → 422 |
| POST | /teacher/bookings/{id}/sessions | start or join the in-app chat session, see [Consultation sessions](#consultation-sessions-in-app-chat) |
| GET | /teacher/bookings/{id}/sessions | the booking's sessions, newest first |
| GET | /teacher/earnings/summary | `?from&to` → `{gross, commission, net, available, pending, paid_out}` |
| GET | /teacher/earnings/transactions | `?from&to` → `[{id, order_code, source_type, title, gross_amount, commission_amount, net_amount, status, created_at}]` |
| GET | /teacher/payouts | `?page&page_size` → paginated list (`meta`) of the caller's own payouts, newest first: `{id, teacher_id, teacher_name, amount, status, note, simulated, created_at, processed_at}` |
| GET | /teacher/reviews | own reviews |

All `/teacher/*` require role TEACHER; ownership is enforced per resource.

## Consultation sessions (in-app chat)

Implemented in TT-031 ([ADR 0019](../adr/0019-in-app-only-consultation-sessions.md)). A consultation happens only inside TemanTumbuh, as a text chat session that belongs to one booking. No external link is ever provided. Sessions and messages are stored in PostgreSQL and are never cached.

| Method | Path | Auth | Body → Response |
|---|---|---|---|
| POST | /bookings/{id}/sessions | PARENT | empty body or `{}` (any body is ignored) → 201 new ConsultationSession, or 200 the booking's existing `ACTIVE` session (the caller joins it). 404 not the caller's booking; 409 `BOOKING_NOT_CONFIRMED`; 409 `SESSION_WINDOW_CLOSED` |
| POST | /teacher/bookings/{id}/sessions | TEACHER | same as above for the booking's Teacher |
| GET | /bookings/{id}/sessions | PARENT | → `{data: ConsultationSession[]}` (plain array, no `meta`), newest first (`started_at`, then `id`), at most 100. 404 not the caller's booking |
| GET | /teacher/bookings/{id}/sessions | TEACHER | same as above for the booking's Teacher |
| GET | /consultation-sessions/{id} | participant | → ConsultationSession; stays readable after the end |
| POST | /consultation-sessions/{id}/heartbeat | participant | empty body or `{}` (any body is ignored) → ConsultationSession; 409 `SESSION_ENDED` if ended |
| POST | /consultation-sessions/{id}/end | participant | `{reason?: "LEFT_APP"|"USER_ENDED"}` → ConsultationSession. An empty body, `{}` or a missing/null `reason` means `USER_ENDED`. Idempotent: an ended session is returned unchanged (200). 422 for another reason value or an unknown field |
| GET | /consultation-sessions/{id}/messages | participant | `?after_seq=0&limit=100` (`after_seq` ≥ 0, default 0; `limit` 1–200, default 100; else 422) → `{data: ConsultationMessage[]}` (plain array) with `seq > after_seq`, ascending `seq`. Readable after the session ended |
| POST | /consultation-sessions/{id}/messages | participant | `{body}` → 201 ConsultationMessage. `body` is trimmed and must be 1–2000 characters (422 otherwise; unknown fields also 422); 409 `SESSION_ENDED` if the session is not `ACTIVE` |
| POST | /consultation-sessions/{id}/video | participant | TT-048, ADR 0025. Empty body or `{}` (any field 422) → ConsultationVideo: a LiveKit join token for the room `tt-<session id>`, valid 10 min and never past `closes_at`. Only for an `ACTIVE` session (409 `SESSION_ENDED`) of a `VIDEO_CALL` or `BOTH` booking (409 `VIDEO_NOT_AVAILABLE` for `CHAT`). Counts as presence. 503 `VIDEO_NOT_CONFIGURED` without LiveKit settings, 503 `VIDEO_UNAVAILABLE` when the LiveKit server cannot create the room. No meeting link is ever returned; the room is closed when the session ends |

Rules (all enforced by the backend):
- **Participants.** "participant" means the booking's Parent or the booking's Teacher. Anyone else (other Parents and Teachers, and Admins) gets 404 `NOT_FOUND` on every session endpoint; a malformed id is also 404. A Teacher calling a `/bookings/{id}/sessions` route or a Parent calling a `/teacher/...` route gets 403 (role groups).
- **Start.** The booking must be the caller's own (404), `CONFIRMED` (409 `BOOKING_NOT_CONFIRMED`), and now must be within `[start_at − 10 min, end_at]` (409 `SESSION_WINDOW_CLOSED`). `closes_at` is the booking `end_at`. At most one `ACTIVE` session exists per booking: the booking row is locked while starting and a partial unique index backs it up, so parallel starts return one session (one 201, the others 200). The starter's `*_joined_at` is set. The other participant is notified when a new session is created: type `CONSULTATION_SESSION_STARTED`, category `CONSULTATION`, deep link `bookings/{booking_id}` (Parent) or `/teacher/consultations/{booking_id}/session` (Teacher), `data: {booking_id, session_id}`. At most one such notification is sent per booking and recipient within 10 minutes, so ending and restarting does not notify again; a join never notifies.
- **Presence (join and heartbeat).** A start (join), a heartbeat or a sent message from a role sets its `*_joined_at` the first time and always refreshes its last heartbeat (not returned). Sending therefore makes a role subject to the 30 s timeout even if it never called start or heartbeat. Reading (`GET` session, messages or lists) never counts as presence. Clients send a heartbeat every 10 s while the chat is open and poll messages every 2–3 s while it is `ACTIVE`.
- **Expiry.** On every request that touches a session (including the GETs and a start), inside the request transaction with the session row locked, an `ACTIVE` session is ended:
  - with `BOOKING_ENDED` when now is after `closes_at`, or the booking is no longer `CONFIRMED` (completed, cancelled, rescheduled by the Parent, ...), or now is outside the booking's current `[start_at − 10 min, end_at]`;
  - otherwise with `HEARTBEAT_TIMEOUT` when a role that has joined has sent no heartbeat for more than 30 s. A role that never joined does not time out.
  - The end is stored (`status: "ENDED"`, `ended_at`, `end_reason`) even when the request itself is then refused (for example 409 `SESSION_ENDED` on a message). No background worker is involved.
- **End.** `USER_ENDED` is stored as `ENDED_BY_PARENT` or `ENDED_BY_TEACHER` by the caller's role; `LEFT_APP` is stored as is. An `ENDED` session never becomes `ACTIVE` again. Continuing needs an explicit new start (a **new** session id) within the booking window; clients never persist or resume a session id.
- **Messages.** Only participants of an `ACTIVE` session can send. `seq` is a monotonic bigint for the whole database (not per session, so gaps are normal) and is the polling cursor: request `after_seq` = the last `seq` seen. Sending locks the session row, so within one session a message with a lower `seq` is never committed after a higher one. Transcripts stay readable to both participants after the end.
- **Known limitation (review L5, follow-up).** Every request that touches a session, including the polling `GET`s, takes the session row lock `FOR UPDATE` so that expiry is evaluated consistently. Two participants polling every 2–3 s serialize on that row, which is fine at the current scale. There is no per-user rate limit on these routes yet. Planned: lock only when an expiry is due, and/or a per-principal limiter on `/consultation-sessions/*`.
- `seq` is a JSON number (int64). The session lists (`GET .../sessions`) and message lists are `{data: [...]}` without `meta`; the session lists evaluate expiry first, so a stale session already shows `ENDED`.
- Booking responses have no `meeting_url` key; `POST /teacher/bookings/{id}/accept` (empty body or `{}`) and `PATCH /teacher/bookings/{id}` refuse it with 422.
- **Video Call (TT-048, ADR 0025).** A `VIDEO_CALL` or `BOTH` booking uses the same session for its video: clients start or join the session, then call `POST /consultation-sessions/{id}/video` and connect to `url` with `token` (LiveKit SDK). Heartbeats and the end rules stay the same; leaving the app or the page ends the session and the backend closes the room (on the end request, on a lazy expiry, and in a cleanup worker every 30 s that also applies the expiry rules). The LiveKit server must run with room auto-create disabled, so a token of an ended session cannot reopen its room. The token is a media token scoped to one room, not an account token.

## Notifications and devices (any role)

| Method | Path | Notes |
|---|---|---|
| GET | /notifications | `?unread_only=true` own only |
| GET | /notifications/unread-count | `{count}` |
| POST | /notifications/{id}/read | 204 |
| POST | /notifications/read-all | `{updated}` |
| GET/PUT | /notifications/preferences | `{items:[{category, push_enabled, email_enabled}]}` |
| POST | /devices | `{token, platform:"ANDROID"}` → 204 (upsert, re-associates token to caller) |
| DELETE | /devices/{token} | own token → 204 |
| POST | /reports | `{target_type, target_id, reason}` → 201 |

## Admin (role ADMIN)

| Method | Path | Notes |
|---|---|---|
| GET | /admin/dashboard | `{parents, teachers, pending_verifications, pending_materials, orders_by_status:{}, active_subscriptions, bookings_by_status:{}, revenue_total, commission_total, recent_audit:[]}` |
| GET | /admin/users | `?role&status&q` |
| GET | /admin/users/{id} | `{user, suspended_reason, counts:{orders, bookings, materials}, teacher_profile?}`. `suspended_reason` (string or null) is the reason given on the last suspend; null when the user was never suspended or after activate. `teacher_profile` only for teachers. Suspend and activate return the same shape |
| POST | /admin/users/{id}/suspend | `{reason}`; 409 LAST_ADMIN; cannot suspend self |
| POST | /admin/users/{id}/activate | |
| GET | /admin/teachers | `?verification_status&q` |
| GET | /admin/teachers/{id} | profile + verification history + document link |
| GET | /admin/teachers/{id}/verification-document | stream latest document |
| POST | /admin/teachers/{id}/approve | PENDING → VERIFIED |
| POST | /admin/teachers/{id}/reject | `{reason}` PENDING → REJECTED |
| GET | /admin/materials | `?status&q&teacher_id` (PENDING first by default) |
| GET | /admin/materials/{id} | material + files + moderation history |
| GET | /admin/materials/{id}/files/{fileId}/content | stream |
| POST | /admin/materials/{id}/approve | PENDING → APPROVED |
| POST | /admin/materials/{id}/reject | `{reason}` PENDING → REJECTED |
| POST | /admin/materials/{id}/unpublish | `{reason}` APPROVED → UNPUBLISHED |
| POST | /admin/materials/{id}/republish | UNPUBLISHED → APPROVED |
| PATCH | /admin/materials/{id}/featured | `{featured}` |
| GET/POST | /admin/categories | `{type, code?, name, slug, sort_order, is_active}` |
| PATCH/DELETE | /admin/categories/{id} | DELETE 409 when in use |
| GET/POST | /admin/learning/contents | `?category` ; POST LearningContent fields |
| PATCH/DELETE | /admin/learning/contents/{id} | |
| GET/POST | /admin/subscription-plans | **Target state (ADR 0010); implementation pending in TT-006.** Monthly plans only; today any `duration_days` is accepted |
| PATCH | /admin/subscription-plans/{id} | `access` (`MATERIALS`/`AI`/`ALL`, default `MATERIALS` on create) is accepted on create and update. Price changes affect new orders only. Target (ADR 0010, TT-006): the annual plan is disabled (not deleted), history kept |
| GET | /admin/subscriptions | `?status` |
| GET | /admin/orders | `?status&type&from&to&q` |
| GET | /admin/orders/{id} | order + payment events + refunds |
| POST | /admin/orders/{id}/reconcile | Status API re-check |
| GET | /admin/refunds | `?status&page&page_size` → paginated list (`meta`), newest first: `{id, order_id, order_code, reason, status, amount, review_note, reviewed_at, completed_at, created_at}` |
| POST | /admin/refunds/{id}/approve | REQUESTED → APPROVED (Admin then refunds in Midtrans dashboard) |
| POST | /admin/refunds/{id}/reject | `{reason}` |
| GET | /admin/payouts | `?status&page&page_size` → paginated list (`meta`), newest first: `{id, teacher_id, teacher_name, amount, status, note, simulated, created_at, processed_at}` |
| POST | /admin/payouts | `{teacher_id}` bundles EARNED commissions → PENDING payout |
| POST | /admin/payouts/{id}/mark-processed | → PROCESSED_SIMULATED (no money is moved; labelled as simulation) |
| POST | /admin/payouts/{id}/reject | `{reason}` releases commissions |
| GET | /admin/bookings | `?status&teacher_id` |
| POST | /admin/bookings/{id}/cancel | `{reason}` (+ refund REQUESTED if paid) |
| GET | /admin/services | |
| POST | /admin/services/{id}/suspend, /activate | |
| GET | /admin/reports | `?status&target_type` |
| POST | /admin/reports/{id}/resolve | `{status:"RESOLVED"|"DISMISSED", resolution}` |
| GET/PUT | /admin/settings | `{commission_rate_bps, booking_hold_minutes, gesture_simulation_enabled, object_simulation_enabled}`. `gesture_simulation_enabled`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work |
| GET | /admin/integrations | `{midtrans:{configured,is_production}, fcm:{configured}, email:{configured}, redis, mongo}`. `email.configured` reports SMTP (TT-034). Never returns keys or credentials |
| GET/POST | /admin/simulation/labels | `{kind:"GESTURE"|"OBJECT", label, learning_content_id, is_active}`. `kind:"GESTURE"`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work |
| PATCH/DELETE | /admin/simulation/labels/{id} | |
| GET | /admin/simulation/stats | `{mode, gesture:{label:count}, object:{label:count}, total}` aggregated from MongoDB. `gesture`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work |
| GET | /admin/analytics/revenue | `?from&to` → `[{date, gross, commission, orders}]` |
| GET | /admin/audit-logs | `?actor_id&action` |
| POST | /admin/notifications/broadcast | `{audience:"PARENT"|"TEACHER"|"ALL", title, body}` → `{recipients}` |

Every admin mutation writes `administrative_audit_logs`.
