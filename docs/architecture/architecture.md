# TemanTumbuh Architecture

Owner: temantumbuh-architect. Decisions with trade-offs are recorded in `docs/adr/`.

> **Concept revision (2026-11-16).** These decisions change the target design:
> - [ADR 0007](../adr/0007-child-learning-profile.md): a child learning profile under the Parent account;
> - [ADR 0008](../adr/0008-object-detection-only-ai.md): Object Detection is the only AI feature, and gesture is deprecated;
> - [ADR 0009](../adr/0009-parent-camera-gate.md): a parent gate before the camera (`BiometricPrompt` first, with an app PIN as the fallback);
> - [ADR 0010](../adr/0010-monthly-subscription-only.md): monthly subscription only.
>
> Sections below describe the system **as implemented** unless they say "target state". The target items are implementation pending in TT-006 to TT-013, plus TT-014 for a real model.

## 1. System overview

```mermaid
flowchart LR
  A[Android Parent app<br/>Kotlin, Compose, CameraX, Room, FCM] -->|HTTPS JSON /api/v1| B
  W[Next.js web<br/>Teacher + Admin<br/>BFF route handlers, httpOnly cookies] -->|HTTPS JSON /api/v1| B
  B[Go + Gin API<br/>handlers → services → repositories]
  B --> PG[(PostgreSQL<br/>source of truth)]
  B --> MG[(MongoDB<br/>learning + simulation events)]
  B --> RD[(Redis<br/>cache-aside, public data only)]
  B --> FS[(Storage interface<br/>local disk → S3 later)]
  B -->|Snap API, Status API| MT[Midtrans Sandbox]
  MT -->|HTTP notification webhook| B
  B -->|FCM HTTP v1| FCM[Firebase Cloud Messaging]
  FCM --> A
```

One Go process runs the HTTP server plus background workers (notification outbox dispatcher, booking-hold expiry, subscription expiry and reminders, payment reconciliation, consultation reminders). Workers use `FOR UPDATE SKIP LOCKED`, so several API replicas can run safely.

## 2. Repository layout

```
backend/            Go module (cmd/api, cmd/seed, internal/..., migrations/)
web/                Next.js App Router (Teacher /teacher/*, Admin /admin/*)
android/            Gradle project, app module id.temantumbuh.app
docs/architecture/  this file
docs/adr/           architecture decision records
docs/api/           API contract (api.md) — owned by backend
docs/database/      ERD, data placement, Mongo documents, cache keys
docs/design/        design system
docs/qa/, docs/reviews/
docker-compose.yml  PostgreSQL, MongoDB, Redis for local development
```

## 3. Backend layering

```
internal/
  config/        env parsing and validation
  platform/      db (pgx pool, tx helper), mongo, cache (Redis), storage, logger
  httpx/         error type, JSON envelope, pagination, request binding
  auth/          JWT, bcrypt, refresh tokens, middleware (Authenticate, RequireRole)
  payment/       Provider interface, midtrans provider, status mapping, mock (tests only)
  notify/        Notify service (writes notification + outbox in caller tx), outbox worker, FCM sender
  simulation/    GestureSimulator (deprecated, ADR 0008) / ObjectSimulator interfaces + deterministic implementations
  modules/<name> handler.go, service.go, repository.go per bounded module
```

Modules: `users` (auth, me, admin users), `teachers` (profiles, verification), `catalog` (categories, learning content, subscription plans), `materials` (CRUD, files, moderation), `learning` (sessions in Mongo, simulation endpoints), `commerce` (orders, payments, webhook, entitlements, subscriptions, refunds, commissions, payouts), `consultations` (services, availability, slots, bookings, reviews), `notifications` (list, read state, preferences, devices), `admin` (dashboard, settings, audit logs, reports, analytics).

Rules: handlers only parse/validate and map errors; services own business rules and transactions; repositories own SQL. Cross-module calls go through service interfaces, never another module's repository.

## 4. Data responsibilities

| Store | Holds | Never holds |
|---|---|---|
| PostgreSQL | users, roles, tokens, teacher profiles/verification, categories, learning content, simulation labels, materials/files/moderation, plans, orders/items/payments/payment events, entitlements, subscriptions, refunds, commissions, payouts, services, availability, bookings, reviews, notifications/outbox/preferences/device tokens, reports, audit logs, platform settings | learning telemetry streams |
| MongoDB | `learning_sessions`, `learning_events` (incl. simulated object results, and gesture results while gesture is being phased out) | payments, subscriptions, bookings, users, entitlements |
| Redis | cached public, stable reads (learning content, categories, approved material catalog pages, public teacher profiles, plans, simulation config) | auth/session state, entitlements, payment/order/subscription status, booking availability, private data |
| Storage | uploaded files under `public/` (covers, teacher photos) and `private/` (material files, verification documents) | — |

Mongo documents reference PostgreSQL by `parent_id` / `content_id` only. Details: `docs/database/data-placement.md`.

## 5. Authentication

- Access token: JWT HS256, 15 min, claims `sub`, `role`, `ver` (token version). Refresh token: random 32 bytes, stored as SHA-256 hash in `refresh_tokens`, 30 days, rotated on every refresh; reuse of a revoked token revokes the whole family.
- Each authenticated request loads the user's current `role`, `status`, and `token_version` from PostgreSQL (primary-key lookup, not cached), so suspension and password changes take effect immediately.
- Android stores tokens encrypted with an Android Keystore key. Web stores them in httpOnly, Secure, SameSite=Lax cookies set by Next.js route handlers; browser JavaScript never sees them.
- Admins are created only by `go run ./cmd/seed admin` (development) — there is no public admin registration.

## 6. Payment flow (Midtrans Snap)

```mermaid
sequenceDiagram
  participant C as Client
  participant B as Backend
  participant M as Midtrans
  C->>B: POST /orders {type, item id}
  B->>B: validate item + rules, price from DB, insert order+item+payment (PENDING) in one tx
  B->>M: POST /snap/v1/transactions (server key)
  M-->>B: token, redirect_url
  B-->>C: order + snap token/redirect_url (+ client key)
  C->>M: complete payment in Snap
  M->>B: POST /payments/midtrans/notification
  B->>B: verify SHA512 signature, order id, gross amount
  B->>M: GET /v2/{order_id}/status (authoritative re-check)
  B->>B: tx: lock payment row, monotonic state transition, fulfil once (entitlement / subscription / booking), commission, notifications + outbox
  B-->>M: 200
  C->>B: GET /orders/{id} or POST /orders/{id}/refresh-status
```

- Internal payment/order status: `PENDING → PAID | FAILED | EXPIRED | CANCELLED`, `PAID → REFUNDED`. `PAID` and `REFUNDED` are never downgraded. A late `PAID` after `EXPIRED/CANCELLED/FAILED` is accepted (money was captured) and fulfilment re-validates.
- Midtrans mapping: `capture`+`accept` → PAID; `capture`+`challenge` → PENDING; `capture`+`deny`, `deny`, `failure` → FAILED; `settlement` → PAID; `pending` → PENDING; `cancel` → CANCELLED; `expire` → EXPIRED; `refund` → REFUNDED; `partial_refund` → stays PAID, event recorded.
- Fulfilment is idempotent through unique constraints: `entitlements(parent_id, material_id)`, `subscriptions(order_id)`, `commissions(order_id)`, notification `dedupe_key`.
- Consultation payment: booking holds the slot (`PENDING_PAYMENT`, `hold_expires_at` = order expiry). If the payment succeeds after the hold expired and the slot was taken, the booking becomes `CANCELLED` (reason `SLOT_UNAVAILABLE`), a `refunds` row is created in `REQUESTED`, and Parent + Admins are notified. See ADR 0004.
- Refunds: Admin approves a request, executes the refund in the Midtrans dashboard, then runs reconcile. `refunds.status = COMPLETED` and `payments.status = REFUNDED` are set only when Midtrans reports `refund`.
- Reconciliation worker re-checks `PENDING` payments older than 15 minutes via the Status API.

## 7. Notifications

- `notify.Service.Send(ctx, tx, Event)` inserts the `notifications` row (unique `(user_id, dedupe_key)`) and one `notification_outbox` row per enabled external channel inside the caller's transaction. A rolled-back business tx leaves no notification.
- The outbox worker claims due rows with `SKIP LOCKED`, sends FCM pushes to all of the user's device tokens, deletes tokens reported `UNREGISTERED`/`INVALID_ARGUMENT`, retries with exponential backoff (max 5 attempts), and marks `SENT`, `FAILED`, or `SKIPPED` (channel not configured / user preference off).
- In-app notifications are always created; preferences control push (and email, not implemented in this phase).

## 8. Caching

Cache-aside through `cache.Cache` (Get/Set/Delete/DeletePrefix with TTL). Keys `tt:v1:<domain>:<...>`. Every write path that changes cached data invalidates the affected keys after commit. Redis errors are logged and treated as a miss; writes still succeed. Key list and TTLs: `docs/database/cache.md`.

## 9. AI: Object Detection (simulated today)

**Target state ([ADR 0008](../adr/0008-object-detection-only-ai.md), [ADR 0009](../adr/0009-parent-camera-gate.md)); implementation pending.**
- Object Detection is the only AI feature. It returns detected objects with name, bounding box, confidence and, where supported, category. The exact contract will be defined in TT-009.
- Each detected object links to learning content, teaching instructions and suggested parent–child activities, through deterministic business logic.
- The camera is initialised only after the local parent gate succeeds. `BiometricPrompt` is the primary method. An app PIN is the fallback when biometrics are unavailable or cannot be used, or when a biometric attempt fails or is cancelled. These are alternatives, not two steps.
- A real model is a future task (TT-014). It starts only after the human explicitly approves its scope (model, dataset, training, dependencies, downloads, real frame inference).

**As implemented today:**
- Gesture simulation is **deprecated** and still present until it is phased out.
- The object flow is a parent-selected label, with no bounding box, confidence or category.
- There is no camera gate.

The rest of this section describes the current implementation.

`simulation.GestureSimulator` and `simulation.ObjectSimulator` return `Result{Mode: "SIMULATED", Label, ...}` deterministically from the label the parent selects in Demo Mode. Labels map to learning content through `simulation_labels`. Every response carries `mode: "SIMULATED"` and a disclaimer; clients show "Simulasi AI · Mode Demo". A future real model implements the same interfaces. No model, AI API, or API key is used.

## 10. Security baseline

bcrypt (cost 12) passwords; server-side role + ownership checks on every route; validation on all inputs; upload allowlist by sniffed MIME type and size; private files served only after an entitlement/ownership check; CORS allowlist from env; rate limiting on auth and webhook endpoints; no secrets, tokens, or passwords in logs; Midtrans server key only on the backend; audit log for admin actions; the last active Admin cannot be suspended.
