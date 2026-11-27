# TemanTumbuh REST API Contract v1

Owner: temantumbuh-backend. Clients (Android, Web) consume this contract; request missing endpoints from the backend instead of inventing them. Breaking changes are announced before they are made.

## Revised concept: target state and deprecations (TT-005, 2026-11-16)

This contract still documents what the running backend implements. Items affected by the revised concept are annotated where they appear. None of the target states below is implemented yet; deprecated items still work as documented.

- **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work. This covers `POST /simulation/gesture`, the `GESTURE` session category, the `GESTURE` simulation result kind and label kind, `finger_count`, the gesture fields in `/simulation/config`, `/admin/settings` and `/admin/simulation/stats`. See [ADR 0008](../adr/0008-object-detection-only-ai.md). Phase-out implementation is pending in TT-006.
- **Target state (ADR 0008); implementation pending in TT-009.** Object Detection is the only AI feature. The object simulation result will become a detection result (object name, bounding box, confidence and, where supported, category). The exact request/response shape will be defined in TT-009. Simulated results keep `mode: "SIMULATED"` and the disclaimer.
- **Target state (ADR 0010); implementation pending in TT-006.** Subscriptions are monthly only, with manual renewal by repurchase (no auto-renew). The annual plan is disabled, not deleted; its order and subscription history is kept. See [ADR 0010](../adr/0010-monthly-subscription-only.md).
- **Target state (ADR 0007); implementation pending in TT-007.** A child learning profile owned by a Parent account. The child has no login, account or role. Endpoints and fields will be defined in TT-007. See [ADR 0007](../adr/0007-child-learning-profile.md).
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
- Rate limits: login/register 10 burst then 1 per 6 s per client; refresh/logout 60 burst; failed logins 10 per account then 1 per minute (429 `RATE_LIMITED`). The BFF may send `X-TT-Client-IP` with `X-TT-BFF-Key` (= `BFF_SHARED_SECRET`).
- Streamed files carry `Content-Security-Policy: sandbox` and private files `Cache-Control: private, no-store`.

Base URL: `{API_BASE_URL}/api/v1`. JSON, UTF-8. Times are RFC 3339 UTC. Money is integer IDR (`int64`, no decimals). IDs are UUID strings.

## Conventions

Success: `{"data": <object|array>, "meta": {"page":1,"page_size":20,"total":134}}` (`meta` only on lists).
Error: `{"error": {"code": "VALIDATION_ERROR", "message": "human readable", "details": {"field": "reason"}}}`.

| HTTP | code | When |
|---|---|---|
| 400 | BAD_REQUEST | malformed JSON / params |
| 401 | UNAUTHENTICATED | missing/invalid/expired access token (`TOKEN_EXPIRED` when expired) |
| 403 | FORBIDDEN | wrong role, not owner, account suspended (`ACCOUNT_SUSPENDED`), teacher not verified (`TEACHER_NOT_VERIFIED`) |
| 404 | NOT_FOUND | missing or not visible to caller |
| 409 | CONFLICT | state conflict: `INVALID_TRANSITION`, `SLOT_UNAVAILABLE`, `ALREADY_OWNED`, `EMAIL_TAKEN`, `SIMULATION_DISABLED`, `LAST_ADMIN` |
| 413 | FILE_TOO_LARGE | upload limit |
| 415 | UNSUPPORTED_FILE_TYPE | upload type |
| 422 | VALIDATION_ERROR | field validation (`details` per field) |
| 429 | RATE_LIMITED | too many requests |
| 502 | PAYMENT_PROVIDER_ERROR | Midtrans unreachable/rejected |
| 503 | SERVICE_UNAVAILABLE | dependency down (e.g. MongoDB for learning sessions) |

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
Plan          { "id", "name", "description", "price", "duration_days", "benefits": [""], "is_active" }
Order         { "id", "order_code", "type", "status", "total_amount", "currency": "IDR",
                "items": [{ "item_type", "title", "unit_price", "quantity", "material_id", "plan_id", "booking_id" }],
                "payment": Payment, "expires_at", "paid_at", "created_at", "updated_at" }
Payment       { "provider": "MIDTRANS", "status", "snap_token", "redirect_url", "payment_type",
                "client_key", "is_production" }      // snap_token/redirect_url only while PENDING and only to the owner
Subscription  { "id", "plan": Plan, "status", "starts_at", "ends_at", "order_id", "created_at" }
Service       { "id", "teacher_id", "title", "description", "duration_minutes", "price", "is_active", "is_suspended" }
Slot          { "start_at", "end_at" }
Booking       { "id", "service": Service, "teacher": {"id","name","photo_url"}, "parent": {"id","name"},
                "start_at", "end_at", "status", "topic_note", "meeting_url", "teacher_notes",
                "cancel_reason", "hold_expires_at", "order_id", "review": Review|null, "created_at" }
Review        { "id", "booking_id", "rating", "comment", "parent_name", "created_at" }
Notification  { "id", "type", "category", "title", "body", "deep_link", "data": {}, "read_at", "created_at" }
LearningSession { "id", "category_codes": [""], "activities_attempted", "activities_completed",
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
| GET | /health/ready | - | `{"postgres":"up","redis":"up|down","mongo":"up|down","midtrans":"configured|not_configured","fcm":"configured|not_configured"}`; 503 if postgres down |

## Auth and account

| Method | Path | Auth | Body → Response |
|---|---|---|---|
| POST | /auth/register/parent | - | `{name(2-100), email, password(8-72, letter+digit), phone?}` → 201 `{user, tokens}`; 409 EMAIL_TAKEN |
| POST | /auth/register/teacher | - | `{name, email, password, phone?, bio?, expertise?[]}` → 201 `{user, tokens, teacher_profile}` (verification PENDING, Admins notified) |
| POST | /auth/login | - | `{email, password}` → `{user, tokens}`; 401 INVALID_CREDENTIALS; 403 ACCOUNT_SUSPENDED; rate limited |
| POST | /auth/refresh | - | `{refresh_token}` → `{tokens}` (rotated; old token invalid) |
| POST | /auth/logout | - | `{refresh_token, device_token?}` → 204 (revokes refresh token, removes device token) |
| GET | /me | any | → `{user, teacher_profile?}` |
| PATCH | /me | any | `{name?, phone?, language?("id"|"en")}` → `{user}` |
| POST | /me/password | any | `{current_password, new_password}` → 204; revokes all refresh tokens and existing access tokens |

**Target state (ADR 0007); implementation pending in TT-007.** A Parent account will be able to manage child learning profiles. A profile is data owned by the Parent, not a user: no login, credentials, tokens or role (roles stay `PARENT`, `TEACHER`, `ADMIN`). The approved rules that the future endpoints must follow:
- a profile holds a nickname, the birth year only and learning needs;
- creation is allowed for an estimated age (current year − birth year) of 0–7 and refused at 8 or older;
- an existing profile at 8 or older is kept, with a notice;
- profiles are unreachable while the Parent is suspended;
- on Parent account deletion, the profiles are deleted, the account is anonymised and required transaction records are kept.

Endpoints and field names will be defined in TT-007; none exist today. There is no Parent account-deletion endpoint today.

## Learning content and simulation

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | /learning/categories | - | LEARNING categories (active), cached |
| GET | /learning/contents | - | `?category=NUMBER|LETTER|VOCABULARY|OBJECT` → LearningContent[] (active, sorted), cached |
| GET | /simulation/config | PARENT | `{mode:"SIMULATED", gesture_enabled, object_enabled, gesture_labels:[{label, content}], object_labels:[{label, content}], disclaimer}` |
| POST | /simulation/gesture | PARENT | `{selected_label:"0".."5", session_id?}` → SimulationResult; 409 SIMULATION_DISABLED; 422 unknown label |
| POST | /simulation/object | PARENT | `{selected_label:"apple", session_id?}` → SimulationResult |
| POST | /learning/sessions | PARENT | `{category_code}` → 201 LearningSession |
| POST | /learning/sessions/{id}/events | PARENT | `{type:"ITEM_VIEWED"|"ITEM_COMPLETED"|"AUDIO_PLAYED", content_id?, category_code?}` → 204 |
| POST | /learning/sessions/{id}/complete | PARENT | → LearningSession (idempotent) |
| GET | /learning/sessions | PARENT | own sessions, newest first |
| GET | /learning/sessions/{id} | PARENT | own only (404 otherwise) |

Simulation results with `session_id` are recorded as `SIMULATION_RESULT` events. Learning session endpoints return 503 when MongoDB is unavailable.

- `POST /simulation/gesture`, the `gesture_enabled` and `gesture_labels` fields of `/simulation/config`, and `category_code: "GESTURE"` on sessions: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work.
- `POST /simulation/object` stays (simulated and labelled as simulation). **Target state (ADR 0008); implementation pending in TT-009.** Its response will become a detection result; the contract will be defined in TT-009.
- **Target state (ADR 0007, decision O8); implementation pending in TT-007.** A learning session may optionally be linked to one child learning profile, and the backend checks that the child belongs to the authenticated Parent. The field name and shape will be defined in TT-007; no such field exists today. When the linked child profile or the Parent account is deleted, identifiable session records and events are deleted or irreversibly anonymised. Only genuinely anonymous aggregates may be kept (ADR 0007, Q3); none exist today.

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
| GET | /teachers/{id}/slots | - | `?service_id&from=YYYY-MM-DD&days=1..14` → Slot[] free slots (Asia/Jakarta), authoritative DB read, not cached |
| GET | /subscription-plans | - | active plans, cached. **Target state (ADR 0010); implementation pending in TT-006.** Only the monthly plan is listed; today the annual plan is still returned |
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
| GET | /me/subscription | PARENT | current ACTIVE Subscription or `null` |
| GET | /me/subscriptions | PARENT | history |
| POST | /payments/midtrans/notification | - (signature) | Midtrans HTTP notification. 200 on processed/duplicate, 403 invalid signature, 404 unknown order, 422 amount mismatch |

## Consultations (Parent)

| Method | Path | Auth | Notes |
|---|---|---|---|
| POST | /bookings | PARENT | `{service_id, start_at, topic_note?(≤500)}` → 201 Booking `PENDING_PAYMENT` with `hold_expires_at`; 409 SLOT_UNAVAILABLE |
| GET | /me/bookings | PARENT | `?status&scope=upcoming|past` |
| GET | /bookings/{id} | PARENT/TEACHER/ADMIN | parent owner, teacher owner, admin |
| POST | /bookings/{id}/cancel | PARENT | `{reason}`; allowed ≥24h before start for WAITING_CONFIRMATION/CONFIRMED (creates refund REQUESTED if paid); PENDING_PAYMENT any time |
| POST | /bookings/{id}/reschedule | PARENT | `{start_at}` ≥24h before current start; WAITING_CONFIRMATION/CONFIRMED only |
| POST | /bookings/{id}/review | PARENT | `{rating 1-5, comment?}` COMPLETED only, once |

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
| GET/POST | /teacher/services | POST `{title, description, duration_minutes(15-180), price}`; requires VERIFIED |
| PATCH | /teacher/services/{id} | partial update incl. `is_active` |
| GET/PUT | /teacher/availability | PUT `{rules:[{weekday 0-6 (0=Sunday), start_time "HH:MM", end_time "HH:MM"}]}` replaces all; timezone Asia/Jakarta |
| GET | /teacher/bookings | `?status&scope=upcoming|past` |
| GET | /teacher/bookings/{id} | owner |
| POST | /teacher/bookings/{id}/accept | `{meeting_url (https)}` WAITING_CONFIRMATION → CONFIRMED |
| POST | /teacher/bookings/{id}/reject | `{reason}` WAITING_CONFIRMATION → REJECTED (+ refund REQUESTED) |
| POST | /teacher/bookings/{id}/cancel | `{reason}` CONFIRMED → CANCELLED (+ refund REQUESTED) |
| POST | /teacher/bookings/{id}/reschedule | `{start_at}` CONFIRMED/WAITING_CONFIRMATION |
| POST | /teacher/bookings/{id}/complete | `{teacher_notes?}` CONFIRMED and started → COMPLETED (commission EARNED) |
| POST | /teacher/bookings/{id}/no-show | CONFIRMED and ended → NO_SHOW (commission EARNED) |
| PATCH | /teacher/bookings/{id} | `{meeting_url?, teacher_notes?}` |
| GET | /teacher/earnings/summary | `?from&to` → `{gross, commission, net, available, pending, paid_out}` |
| GET | /teacher/earnings/transactions | `?from&to` → `[{id, order_code, source_type, title, gross_amount, commission_amount, net_amount, status, created_at}]` |
| GET | /teacher/payouts | `?page&page_size` → paginated list (`meta`) of the caller's own payouts, newest first: `{id, teacher_id, teacher_name, amount, status, note, simulated, created_at, processed_at}` |
| GET | /teacher/reviews | own reviews |

All `/teacher/*` require role TEACHER; ownership is enforced per resource.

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
| PATCH | /admin/subscription-plans/{id} | price changes affect new orders only. Target (ADR 0010, TT-006): the annual plan is disabled (not deleted), history kept |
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
| GET | /admin/integrations | `{midtrans:{configured,is_production}, fcm:{configured}, redis, mongo}` — never returns keys |
| GET/POST | /admin/simulation/labels | `{kind:"GESTURE"|"OBJECT", label, learning_content_id, is_active}`. `kind:"GESTURE"`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work |
| PATCH/DELETE | /admin/simulation/labels/{id} | |
| GET | /admin/simulation/stats | `{mode, gesture:{label:count}, object:{label:count}, total}` aggregated from MongoDB. `gesture`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work |
| GET | /admin/analytics/revenue | `?from&to` → `[{date, gross, commission, orders}]` |
| GET | /admin/audit-logs | `?actor_id&action` |
| POST | /admin/notifications/broadcast | `{audience:"PARENT"|"TEACHER"|"ALL", title, body}` → `{recipients}` |

Every admin mutation writes `administrative_audit_logs`.
