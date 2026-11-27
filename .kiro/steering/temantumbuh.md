---
inclusion: always
---

# TemanTumbuh — Shared Project Rules

## Product
TemanTumbuh is an educational platform that helps parents accompany young children in learning numbers, letters, vocabulary, and everyday objects.

## Application roles
1. Parent — Android application.
2. Teacher — web dashboard.
3. Admin — web administration panel.

The child is NOT an application account, login role, or independent system user. Never create child accounts, child logins, or child profiles. Learning activity belongs to the Parent account.

## Technology stack
- Android: Kotlin, Jetpack Compose, CameraX.
- Web: Next.js, TypeScript.
- Backend: Go, Gin, REST API.
- Relational database: PostgreSQL (source of truth for accounts, roles, materials, purchases, transactions, subscriptions, consultations, bookings, earnings).
- NoSQL database: MongoDB only for flexible activity/event data (e.g. learning session events, interaction logs). Do not duplicate relational business data there.
- Cache: Redis (shared backend cache, cache-aside). Android: Room (content cache) + DataStore (preferences).
- Notifications: in-app notifications persisted in PostgreSQL, transactional outbox, Android push via FCM, web notification center. Email only when a provider is configured.
- Payments: Midtrans (Sandbox first) behind a payment provider interface. Mock provider allowed in tests only.
- File storage: local development storage behind a storage interface so object storage can replace it later.
- AI features: dummy/simulation mode only.

## Architecture rules (summary; details in `docs/architecture/`)
- REST API under `/api/v1`, consistent error body `{"error":{"code","message","details"}}`.
- Never trust client-submitted prices, payment status, entitlements, commissions, or roles.
- Related business writes run in one PostgreSQL transaction.
- Redis is never the authority for auth, authorization, payment/order status, subscription validity, entitlements, booking availability, refunds, or payouts. Never cache private user data under public keys. Redis outages must degrade to the database, not fail requests or fake cache hits.
- Cache keys: `tt:v1:<domain>:<id|query-hash>`. Invalidate on every write that changes cached data.
- Notifications: write the notification + outbox row in the same transaction as the business event; deliveries are idempotent (dedupe key per event+recipient).
- Midtrans: Server Key stays on the backend only. Entitlements are granted only after a verified webhook (SHA512 signature, order ID, gross amount) or a server-side status check. A client redirect is never proof of payment. Status transitions are monotonic: a settled payment is never downgraded by an older notification. External delivery (FCM, email, Midtrans) is never reported as working without configured credentials and observed evidence.

## AI development constraint
- Do not train or integrate a real AI model in the current phase.
- Do not require AI API keys.
- Gesture recognition and object recognition return explicit simulated results.
- Keep simulation code isolated behind an interface so real inference can be added later.
- Label simulated results as simulated in code, API responses, and UI. Never present them as real AI predictions.

## Engineering rules
- Inspect existing code before modifying it. Preserve working features. Avoid unnecessary rewrites.
- Keep modules separated and maintainable.
- Configuration and secrets come from environment variables. Provide `.env.example`; never commit real secrets.
- Enforce authentication and authorization in the backend. Frontend checks are UX only.
- The database is the source of truth for persisted business data. No hardcoded arrays as permanent data sources for business features (seed scripts are fine).
- Keep API contracts and database changes coordinated (see collaboration rules).
- Add input validation and consistent error handling.
- Test important workflows. Never claim an untested feature works; report what was actually run.
- Document setup and execution commands.
- Document assumptions and unresolved limitations.
- Work within your assigned scope; coordinate cross-module changes.

## Design rules
- Warm, friendly, modern, accessible.
- Starting background color: #FAF0E6 (warm cream).
- Soft green, blue, yellow, and orange accents.
- One consistent design system across web and Android. Child-facing learning screens may be playful; Teacher/Admin dashboards stay professional.

## Planned repository layout and ownership
The Architect may revise this layout; update this section when it changes.

| Path | Owner |
|---|---|
| `backend/` (Go/Gin) | temantumbuh-backend |
| `backend/migrations/`, `backend/internal/seed/` | temantumbuh-database |
| `android/` | temantumbuh-android |
| `web/` | temantumbuh-web |
| `docs/architecture/`, `docs/adr/`, `docs/checklist.md` | temantumbuh-architect |
| `docs/api/` (API contract, `api.md`) | temantumbuh-backend |
| `docs/database/` (ERD, data placement) | temantumbuh-database |
| `docs/design/` (design system) | temantumbuh-uiux |
| `docs/qa/`, `e2e/` | temantumbuh-qa |
| `docs/reviews/` | temantumbuh-reviewer |
| Root files (`README.md`, `docker-compose.yml`, `.env.example`) | temantumbuh-architect (others propose changes) |
