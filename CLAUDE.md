# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

TemanTumbuh is an education platform that helps parents of children aged 3–6 be their child's first teacher at home: parents prepare and guide learning (numbers, letters, vocabulary, everyday objects), with a marketplace of teacher materials, subscriptions and teacher consultations. Parents use the app; children take part in the activities but do not operate the phone. It's a monorepo with three apps that share one API:

| Path | Stack | Users |
|---|---|---|
| `backend/` | Go + Gin, PostgreSQL, MongoDB, Redis, Midtrans Sandbox, FCM | all |
| `web/` | Next.js 16 App Router, TypeScript, Tailwind v4, zod, vitest | Teacher (`/teacher/*`), Admin (`/admin/*`) |
| `android/` | Kotlin, Compose, CameraX, Room, DataStore, Retrofit, TTS, FCM (package `id.temantumbuh.app`) | Parent |

Claude Code is the only active development environment. `.kiro/` is a legacy archive: never use it for live rules. File ownership and subagents are in `.collaboration/AGENT_MATRIX.md`; the workflow is in `.collaboration/HANDOFF_PROTOCOL.md` (both imported below). Example: `docs/api/api.md` belongs to the backend. Android and web never make up endpoints. If an endpoint is missing, it gets added to the contract first.

## Commands

All commands are PowerShell, run from the directory shown.

**Infrastructure** (repo root): `docker compose up -d` starts PostgreSQL, MongoDB and Redis. Without Docker, run `go run ./cmd/devstack` from `backend/`. It provides an embedded PostgreSQL 16 and in-process Redis, but no MongoDB, so learning-session endpoints return 503. devstack refuses a non-empty data folder whose `PG_VERSION` is not exactly `16`/`16\n`, and prepares the UTF8 database `temantumbuh_dev_utf8`. Migrations and seeds are verified only with devstack: against the Compose database they are not verified (the local-server check may refuse it, and Compose creates `temantumbuh`), see ADR 0015.

**Backend** (`backend/`). Copy `.env.example` to `.env`, set `JWT_SECRET` (≥32 chars in dev), and load the variables into the shell yourself. Nothing loads `.env` automatically. Migrations and seeds follow ADR 0015 and `docs/setup/local-development.md`: every `seed` subcommand needs `APP_ENV` (development/test), `-expect-db` and `-expect-port`; passwords only via `SEED_PASSWORD`; only `seed migrate` changes the schema.
```powershell
go run ./cmd/seed migrate -plan -expect-db <db> -expect-port <port>   # then without -plan; also: reference | admin -email .. | demo (temantumbuh_demo only)
go run ./cmd/api                            # :8080, never migrates: refuses unless the schema is fully migrated and UTF8; GET /api/v1/health/ready
go vet ./...
go test ./... -count=1                      # starts a real embedded PostgreSQL 16 (downloads on first run)
go test ./internal/app -run TestName -count=1
$env:TT_TEST_PG_CACHE="<dir>"               # reuse the downloaded PG binaries between runs
```
`WORKERS_ENABLED=false` disables the background workers.

**Web** (`web/`, `.env.local` with `API_BASE_URL=http://localhost:8080`):
```powershell
npm run dev | npm run build | npm run lint | npm run typecheck
npm test                                    # vitest run (jsdom), files: src/**/*.test.{ts,tsx}
npx vitest run src/lib/bff/proxy-core.test.ts
npx vitest run -t "test name"
```

**Android** (`android/`). JDK 17 and Android SDK 35 are needed. `.tools/` contains a gitignored local toolchain. Set the environment variables for each command only:
```powershell
$env:JAVA_HOME="..\.tools\jdk17"; $env:ANDROID_HOME="..\.tools\android-sdk"
.\gradlew.bat testDebugUnitTest --console=plain
.\gradlew.bat testDebugUnitTest --tests "id.temantumbuh.app.data.ApiContractTest" --console=plain
.\gradlew.bat assembleDebug --console=plain
```
From the repo root, `powershell -File .tools\gw.ps1 <gradle args>` sets this up and prints a short summary of `.tools\build.log`. The API URL comes from `temantumbuh.apiBaseUrl` in `local.properties` and defaults to `http://10.0.2.2:8080`.

**End-to-end smoke test** against a running stack: `powershell -File e2e/smoke.ps1 -Api http://127.0.0.1:8080 -Web http://localhost:3000`.

## Architecture

**Backend.** A single binary serves `/api/v1` and runs the background workers: outbox, booking-hold expiry, subscription expiry and reminders, Midtrans reconciliation, consultation reminders and no-show commission release. Workers use `FOR UPDATE SKIP LOCKED`, so running several replicas is safe. Handlers and services sit in `internal/app` with one file per module (`commerce.go`, `consultations.go`, `materials.go`, …). `docs/architecture/architecture.md` describes a `modules/<name>` layout, but ADR 0001 records the flat `internal/app` layout the code actually uses. Infrastructure packages: `platform` (pgx DB and tx helper, Redis cache, storage), `httpx` (error envelope, binding), `auth`, `payment` (Provider interface, Midtrans, and a mock used only in tests), `notify` (notification and outbox, FCM), `simulation`, `learning` (Mongo store). Migrations are embedded SQL in `migrations/`.

**Backend tests.** `internal/app/harness_test.go` has a `TestMain` that starts embedded PostgreSQL on port 55432, applies migrations and reference seeds, and uses miniredis, an in-memory learning store, and a Midtrans mock or `httptest` server. Most tests are integration tests that go through the HTTP router.

**Invariants the code relies on** (break one and you get a real bug):
- Errors always use the shape `{"error":{"code","message","details"}}`. Never trust prices, payment status, entitlements, commissions or roles sent by a client. Each request reloads the principal (role, status, token_version) from PostgreSQL. Every write that bumps `token_version` (password change, suspension, Admin reset) locks the user row `FOR UPDATE` and revokes that user's refresh tokens in the same transaction; login and refresh lock the row `FOR SHARE` before issuing tokens (ADR 0015, R-01). Refresh tokens do not store `token_version`, so a new bump without that revocation reopens the gap.
- PostgreSQL is the source of truth. MongoDB holds only learning sessions and events, and links to Postgres by ID. Redis is cache-aside for public, stable data only, with keys `tt:v1:<domain>:<...>`. Every write path invalidates the keys it affects after commit. A Redis error counts as a cache miss. Redis is never the authority for auth, authorization, entitlements, payment status, subscriptions, availability, refunds or payouts, and never caches private user data under public keys.
- Related business writes run in one PostgreSQL transaction.
- Notifications: `notify.Service.Send(ctx, tx, ...)` writes the notification and its outbox rows inside the caller's business transaction, with dedupe key `(user_id, dedupe_key)`.
- Payments: the Midtrans Server Key stays on the backend. An entitlement is granted only after a verified Midtrans webhook (SHA512 signature, order ID, gross amount, then a Status API re-check) or a server-side status check. A client redirect never proves payment. Status changes are monotonic: `PAID` and `REFUNDED` are never downgraded. Fulfilment is idempotent through unique constraints. Consultation slot holds follow ADR 0004, and the no-show dispute window follows ADR 0005.
- Optional integrations report honestly. Email is sent only when a provider is configured. With no Midtrans keys, checkout returns 503 `PAYMENT_NOT_CONFIGURED`. With no FCM, outbox rows are marked `SKIPPED`. With no Mongo, learning endpoints return 503. `/health/ready` and `/admin/integrations` report each one.

**Web (BFF).** Browser code never sees tokens. They live in httpOnly cookies that the route handlers under `src/app/api/auth` set. Client calls go through `/api/proxy/*` (`src/lib/bff/proxy-core.ts`), which forwards an allow-list of headers, blocks `auth/*` and `payments/*`, checks same origin on unsafe methods, and refreshes once on `TOKEN_EXPIRED`. `src/proxy.ts` is the Next 16 replacement for middleware. Its role checks run on an unverified JWT decode and only shape the UI. Parent logins on the web are revoked. **Next.js 16 has breaking changes:** read the matching guide in `web/node_modules/next/dist/docs/` before writing Next code (see `web/AGENTS.md`).

**Android.** MVVM: `ui/` → `domain/` → `data/`, with manual DI in `AppContainer`. Tokens are encrypted with an Android Keystore key. Checkout opens the backend's Snap `redirect_url` in a Custom Tab, and on return the app calls `POST /orders/{id}/refresh-status`. `ApiContractTest` decodes JSON captured from the live backend (`src/test/resources/contract/`). Update those fixtures when response shapes change. The Google Services plugin is applied only when `app/google-services.json` exists.

## Product rules

Product decisions D1–D12, O1–O15, R1–R6 and Q1–Q6 (2026-11-16) are recorded in `.collaboration/tasks/TT-005-concept-rules-and-docs.md`. Several rules below describe a **target state**. Where the code still differs, the rule says so; never describe a target as implemented.

- Exactly three roles: `PARENT`, `TEACHER`, `ADMIN` (ADR 0002). A child is never an account, login, credential or role. A child **learning profile** may exist as data owned by one Parent account and is only reachable through that Parent (ADR 0007). It is stored in PostgreSQL and holds only a nickname, the birth year (never a full date of birth) and learning needs, never a photo.
  - The estimated age is current year − birth year, and is only an estimate.
  - A new profile is allowed for estimated ages 0–7 and refused at 8 or older. An existing profile that reaches 8 or older is kept with a notice.
  - On Parent account deletion: the Parent's profiles are deleted, the account is anonymised and can no longer log in, and required transaction records are kept. Identifiable learning-session data is deleted or irreversibly anonymised.

  Target state; not implemented yet (TT-007). Until then, learning activity belongs to the Parent account.
- Child profile first (human request 2026-12-08, TT-042): the Parent app opens the learning menus (Belajar, learning categories, tracing, Tebak Benda, Benda Kesayanganku, Gerak & Joget) only after the Parent has at least one child learning profile; otherwise it shows "Isi profil anak" (`ui/access/ChildGate.kt`). This is an app-flow rule only; the backend does not enforce it.
- Learning is directed and guided by the parent. Screens address the parent and help them teach; the child does not operate the app. Exception (ADR 0023): the parent may let the child draw on a tracing practice screen while staying nearby. The child only draws there; tracing is scored by geometry, not by an AI model.
- The AI features are **Object Detection** (ADR 0008, ADR 0020, ADR 0021) and, since 2026-12-08, on-device **body pose estimation** for the "Gerak & Joget" dance game (ADR 0022: MediaPipe Pose Landmarker Lite, frames in memory only, nothing stored or sent). The old finger-count gesture recognition is deprecated and phased out gradually: existing gesture code stays labelled as simulation until it is removed, and no new finger-gesture work is started. No other AI feature is added.
- Live Android object detection uses the approved pretrained EfficientDet-Lite0 model and MediaPipe Tasks Vision ([ADR 0020](docs/adr/0020-on-device-object-detection.md)). It processes frames locally within the active camera session. The manual object and gesture demos stay behind `simulation` interfaces and return `mode: "SIMULATED"`. The simulation UI keeps its localized demo badge and disclaimer and binds only CameraX Preview.
- The planned local parent gate (ADR 0009) would run before opening the Object Detection camera. The gate has two alternative methods:
  - Android `BiometricPrompt` is the primary method when the device supports it and a biometric is enrolled.
  - An app PIN of 4–6 digits is the fallback when biometrics are unavailable or cannot be used, or when a biometric attempt fails or is cancelled (the parent may switch at once).

  The camera is initialised only after the gate succeeds. One unlock is valid for one camera session.

  PIN lockout:
  - Only wrong PIN submissions count; biometric failures do not.
  - Five consecutive wrong PINs lock the PIN for 30 s, then 1 min, then 5 min, then 15 min at most.
  - After a lockout ends, it takes 5 more wrong PINs to lock again.
  - The counter and the stage reset only after a successful gate or a successful account re-login, never when a lockout expires.
  - Recovery is a new account login with the password, followed by setting a new PIN. The gate is separate from account authentication: it does not replace login and login does not replace it. The app never stores biometric data and only uses the system `BiometricPrompt` result. Target state; not implemented yet (TT-012).
- Two purchase options: a one-time material purchase (permanent entitlement) and a subscription with manual renewal by repurchase. Since 2026-12-08 each plan is offered **monthly (30 days) and yearly (365 days)** at the human's request (ADR 0024 amendment, TT-042), which supersedes the "monthly only" part of ADR 0010.
- Plans by access (ADR 0024, TT-040, TT-042): "Pustaka Ceria" (`MATERIALS`: subscription materials, Rp59.000 / Rp590.000), "Main Ajaib" (`AI`: Tebak Benda camera, Benda Kesayanganku, Gerak & Joget, Menggambar Ajaib; materials still bought separately; Rp69.000 / Rp690.000) and "Tumbuh Lengkap" (`ALL`, Rp99.000 / Rp990.000), each monthly / yearly. One free 3-day AI trial per Parent account (`POST /me/ai-trial`). Access comes only from `GET /me/access` (PostgreSQL, never cached); the app enforces the AI gate with that answer. The learning content cards and the object simulation stay free.
- Marketplace access model (ADR 0014, extends ADR 0010). Target state; not implemented yet (TT-018 Phase 2):
  - Offer types: Free Trial (Admin-approved, price 0, no order), Paid Individual (one material = one chapter), Paid + Subscription Eligible, Subscription Only (price 0, not trial), and bundles (collection, category, whole library). Price 0 alone never means trial.
  - Chapter and bundle purchases are permanent and independent of the subscription. Bundles grant the snapshot of materials taken when the order is created. Prices, owned-chapter deductions, revenue allocation and commissions are computed only by the backend (formulas in ADR 0014).
  - Access is granted only after verified payment (ADR 0003) and is checked by one backend access function. A refund revokes only that order's entitlements.
  - In-app learning content (numbers, letters, vocabulary, objects) stays free and is never gated by Marketplace purchases.
- Suspending a material uses the existing admin unpublish. Access behaviour stays as it is today: a single-purchase buyer keeps download access, because an entitlement does not depend on the material status. A subscriber loses access, because subscription access requires an `APPROVED` material (`backend/internal/app/materials.go`, `materialDownload`).
- Admins can be created only with `go run ./cmd/seed admin`, which is disabled in production. It never changes an existing account; resetting an Admin needs `-admin-id` and `-confirm-reset-admin` (ADR 0015).
- Design: "Warm Nature" identity (ADR 0016, soft sage revision 2026-12-09, TT-045): Soft Cream background `#F7F4EC`, sage primary `#4A704E`, Sage `#DCE7D3` panels, Soft Mustard `#F2CC78` highlights, Soft Terracotta `#E99A78` decoration only, deep sage ink `#2F3B30` text. Android and web share one design system (`docs/design/design-system.md`, mappings in `docs/design/tokens.md`); no hard-coded colours outside the theme files.
- Don't claim something works unless you ran it. Results are recorded in `docs/qa/`, security reviews in `docs/reviews/`, and decisions in `docs/adr/`.

## Engineering rules

- Inspect existing code before changing it; preserve working features; no unnecessary rewrites.
- Config and secrets come from environment variables; keep `.env.example` files current; never commit secrets; never log secrets or personal data.
- The backend enforces authentication, role checks and resource ownership on every protected route. Frontend checks are UX only.
- Persisted business data comes from the database. No hardcoded arrays as permanent data sources (seeds are fine). Uploads go through the storage interface.
- Validate input and use the standard error envelope.
- Document setup commands, assumptions and unresolved limitations.
- Design: accessible (WCAG AA on the cream background); parent-guided learning screens may be playful, Teacher/Admin dashboards stay professional.
- On-device AI remains scoped to object detection (ADR 0020, ADR 0021) and the pose dance game (ADR 0022). Expanding the model, training, dataset, or inference scope requires the human's explicit approval and an ADR.

## Workflow and ownership

@.collaboration/AGENT_MATRIX.md
@.collaboration/HANDOFF_PROTOCOL.md
