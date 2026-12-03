# TT-026 step 4: authentication test readiness (read-only audit)

- **Task:** [TT-026](../../.collaboration/tasks/TT-026-demo-api-testing.md), step 4
- **Date:** 2026-11-28
- **Author:** main session (audit only; no test was run)
- **Target:** demo API `http://127.0.0.1:8081` (PID 4756) on PostgreSQL and MongoDB `temantumbuh_demo`, Redis `/1`, `.tools\devstorage-demo`
- **Method:** reading code and docs, plus read-only database and process checks:
  - code: `backend/internal/app/server.go` (router), `users.go` (auth handlers), `backend/internal/auth/auth.go` (tokens, middleware), `notifications.go`, `admin.go`, `materials.go`, `consultations.go`, `backend/internal/config/config.go`;
  - docs: `docs/api/api.md` sections "Conventions" and "Auth and account";
  - Android auth and device code;
  - data: demo account facts from read-only queries in TT-025 and TT-026 step 2.
- **Not done:** no login, no POST/PUT/PATCH/DELETE, no request to port 8080, no API restart, no change to code, config, data or other docs.

## 1. Summary

- Authentication uses a JWT access token (HS256, TTL **15 min**) and an opaque refresh token (TTL **30 days**), stored as a SHA-256 hash in `refresh_tokens`.
  - Neither `ACCESS_TOKEN_TTL_MINUTES` nor `REFRESH_TOKEN_TTL_DAYS` is set in the shell that started the demo API, so the defaults in `config.go:84-85` apply.
  - The demo API has its own random JWT secret, so tokens from the primary API are not valid here, and vice versa.
- **Every authenticated test needs `POST /auth/login`, and login is a write.** It inserts exactly one `refresh_tokens` row. It does not write `last_login` (no such column exists), an audit log row, a notification or an account-status change.
- No authenticated GET handler writes to PostgreSQL (heuristic scan in step 2, and the step 3 snapshots confirmed it for the public GETs). Side effects of authenticated GETs: Redis db1 cache-aside for public data only, and the in-memory request log.
- Demo passwords are known only to the human. The main session cannot log in on its own and must not receive passwords in chat. Section 7 proposes a way for the human to log in that never exposes the password or the refresh token.
- **Readiness: ready**, once the human approves the actions in section 8.

## 2. Authentication routes

| Method | Path | Middleware | Handler | Request | Success | Errors |
|---|---|---|---|---|---|---|
| POST | `/api/v1/auth/register/parent` | IP rate limit (1 per 6 s, burst 10) | `users.go:80` `register` | `{name, email, password, phone?}` | 201 `{user, tokens}` | 409 `EMAIL_TAKEN`, 422 |
| POST | `/api/v1/auth/register/teacher` | same | `users.go:80` | `+ bio?, expertise?[]` | 201 `{user, tokens, teacher_profile}` | 409, 422 |
| POST | `/api/v1/auth/login` | IP rate limit (as above) + per-email failed-login limit (1 per min, burst 10) | `users.go:143` `login` | `{email, password}` | 200 `{user, tokens}` | 401 `INVALID_CREDENTIALS`, 403 `ACCOUNT_SUSPENDED`, 429 `RATE_LIMITED`, 422 |
| POST | `/api/v1/auth/refresh` | IP rate limit (1 per s, burst 60) | `users.go:220` `refresh` | `{refresh_token}` | 200 `{tokens}` (rotated) | 401 invalid, expired or reused, 403 `ACCOUNT_SUSPENDED` |
| POST | `/api/v1/auth/logout` | same as refresh | `users.go:285` `logout` | `{refresh_token, device_token?}` | 204 (also for unknown tokens) | 422 |
| GET | `/api/v1/me` | `Required` | `users.go:308` | — | `{user, teacher_profile?}` | 401, 403 |
| PATCH | `/api/v1/me` | `Required` | `users.go:327` | `{name?, phone?, language?}` | `{user}` | 422 |
| POST | `/api/v1/me/password` | `Required` | `users.go:351` | `{current_password, new_password}` | 204 | 422 |

`tokens` = `{access_token, refresh_token, token_type:"Bearer", expires_in}`.

Middleware (`auth.go:144-220`):
- **`Required`** checks the `Authorization: Bearer <JWT>` header: HS256, issuer `temantumbuh`, expiry. It then **reloads the user from PostgreSQL** on every request (role, name, email, status, token_version) and refuses when:
  - the token version or role differs: 401 "Token sudah tidak berlaku";
  - the account is not ACTIVE: 403 `ACCOUNT_SUSPENDED`;
  - the token is missing or invalid: 401 `UNAUTHENTICATED`;
  - the token has expired: 401 `TOKEN_EXPIRED`.
- **`Optional`** (public catalogue) ignores an invalid token.
- **`RequireRole`** returns 403 `FORBIDDEN` "Peran Anda tidak memiliki akses".
- All three are read-only.

Contract check: the routes, request fields and status codes above match `docs/api/api.md` lines 127-132 and the error table (lines 43-55). No mismatch found.

## 3. Demo accounts by role (no passwords)

All 8 demo accounts share the password the human typed in TT-025 Phase 4. The Admin password was set in TT-025 Phase 3. The main session knows neither.

| Role | Email | Status | Login result | Demo data |
|---|---|---|---|---|
| ADMIN | `admin@temantumbuh.local` | ACTIVE | 200 | Whole platform: 9 users, 20 orders, 3 refunds (1 COMPLETED, 2 REQUESTED), 2 payouts, 6 bookings, 2 reports (1 OPEN), 26 audit logs, 16 materials (2 PENDING) |
| PARENT | `parent.rina@demo.temantumbuh.local` | ACTIVE | 200 | 12 orders, 6 materials in the library, subscription EXPIRED, 4 bookings (REJECTED, WAITING_CONFIRMATION, CONFIRMED, COMPLETED), 11 unread notifications, 8 learning sessions (1 open) |
| PARENT | `parent.budi@demo.temantumbuh.local` | ACTIVE | 200 | 8 orders, 3 materials in the library, subscription ACTIVE, 2 bookings (CANCELLED, COMPLETED), 5 unread, 4 sessions |
| PARENT | `parent.sari@demo.temantumbuh.local` | ACTIVE | 200 | Empty account (empty states) |
| PARENT | `parent.dodi@demo.temantumbuh.local` | SUSPENDED | **403 `ACCOUNT_SUSPENDED`** with the correct password; 401 with a wrong one | No data; used for the negative test |
| TEACHER | `guru.ani@demo.temantumbuh.local` | ACTIVE, VERIFIED | 200 | 6 materials (4 APPROVED), 2 services, 2 bookings, 1 payout, 1 review |
| TEACHER | `guru.bayu@demo.temantumbuh.local` | ACTIVE, VERIFIED | 200 | 5 materials (4 APPROVED), 1 service, 2 bookings, 1 payout, 1 review |
| TEACHER | `guru.citra@demo.temantumbuh.local` | ACTIVE, VERIFIED | 200 | 5 materials (3 APPROVED), 1 service, 2 bookings, 0 payouts, 0 reviews |
| TEACHER | `guru.dimas@demo.temantumbuh.local` | ACTIVE, verification PENDING | 200 (role TEACHER, status ACTIVE) | No materials or services. GET routes work; actions guarded by `requireVerifiedTeacher` (`consultations.go:79`) or by submit (`materials.go:723`) return 403 `TEACHER_NOT_VERIFIED`, but those are writes and out of scope |

Login for dodi: the password is checked first (`users.go:179`). If it is correct, the status check returns 403 before any token is issued (`users.go:183`), so **no row is written**. A wrong password returns 401 and counts against dodi's in-memory failed-login limit.

## 4. Role and endpoint access matrix (GET only)

Legend: ✔ allowed · 403 = `FORBIDDEN` (wrong role) · 401 = no or invalid token.

| Endpoint (GET, `/api/v1`) | No token | PARENT | TEACHER | ADMIN | Notes |
|---|---|---|---|---|---|
| `/health`, `/health/ready` | ✔ | ✔ | ✔ | ✔ | tested in step 3 |
| `/learning/categories`, `/learning/contents`, `/categories`, `/subscription-plans` | ✔ | ✔ | ✔ | ✔ | public, cached; tested in step 3 |
| `/materials`, `/materials/:id` | ✔ | ✔ (`access` field for the parent) | ✔ (own: any status) | ✔ (any status) | `Optional` auth |
| `/materials/:id/preview`, `/files/public/:name` | ✔ | ✔ | ✔ | ✔ | no demo material has a PREVIEW file, so preview returns 404 |
| `/teachers`, `/teachers/:id`, `/teachers/:id/reviews`, `/teachers/:id/slots` | ✔ | ✔ | ✔ | ✔ | slots are not cached |
| `/me` | 401 | ✔ | ✔ (+ `teacher_profile`) | ✔ | |
| `/notifications`, `/notifications/unread-count`, `/notifications/preferences` | 401 | ✔ | ✔ | ✔ | own rows only |
| `/materials/:id/download` | 401 | entitlement, or active subscription + eligible + APPROVED; else 403 | owner; else 403 | ✔ | streams the MAIN PDF placeholder |
| `/bookings/:id` | 401 | own | own | ✔ | |
| `/simulation/config` | 401 | ✔ | 403 | 403 | returns `mode:"SIMULATED"` and the disclaimer |
| `/learning/sessions`, `/learning/sessions/:id` | 401 | ✔ (own; other parent's id: 404) | 403 | 403 | MongoDB `temantumbuh_demo` |
| `/orders/:id`, `/me/orders`, `/me/library`, `/me/subscription`, `/me/subscriptions`, `/me/bookings` | 401 | ✔ (own) | 403 | 403 | |
| `/teacher/dashboard`, `/profile`, `/materials`, `/materials/:id`, `/materials/:id/files/:fileId/content`, `/materials/:id/moderation`, `/services`, `/availability`, `/bookings`, `/bookings/:id`, `/earnings/summary`, `/earnings/transactions`, `/payouts`, `/reviews` | 401 | 403 | ✔ (own) | 403 | Dimas: empty lists |
| `/admin/dashboard`, `/users`, `/users/:id`, `/teachers`, `/teachers/:id`, `/teachers/:id/verification-document`, `/materials`, `/materials/:id`, `/materials/:id/files/:fileId/content`, `/categories`, `/learning/contents`, `/subscription-plans`, `/subscriptions`, `/orders`, `/orders/:id`, `/refunds`, `/payouts`, `/bookings`, `/services`, `/reports`, `/settings`, `/integrations`, `/simulation/labels`, `/simulation/stats`, `/analytics/revenue`, `/audit-logs` | 401 | 403 | 403 | ✔ | the demo seed writes no verification documents, so that endpoint returns 404 |

## 5. Side effects per endpoint

| Endpoint | PostgreSQL | Redis | MongoDB / storage | Notes |
|---|---|---|---|---|
| `POST /auth/login` (success) | **INSERT 1 `refresh_tokens` row** (new family, expires in 30 days) | — | — | No `last_login` (no column), no audit log, no notification, no status change. The per-email failed-login counter is in memory only |
| `POST /auth/login` (wrong password / unknown email) | none | — | — | in-memory failed-login counter +1 (10 attempts, then 429 for about a minute per email) |
| `POST /auth/login` (dodi, correct password) | none | — | — | 403 before any token is issued |
| `POST /auth/refresh` | UPDATE old row `revoked_at`, INSERT new row (same family) | — | — | Reusing a rotated token revokes the **whole family** (`users.go:257-261`) |
| `POST /auth/logout` | UPDATE `revoked_at` on the matching row; DELETE the `device_tokens` row if `device_token` is sent | — | — | Always 204 |
| `POST /auth/register/*` | INSERT user (+ teacher_profile, teacher_verification, Admin notifications and outbox rows for a teacher) + refresh token | — | — | Out of scope: it creates accounts |
| `PATCH /me`, `POST /me/password` | UPDATE users; the password change bumps `token_version` and revokes all refresh tokens | Teacher: cache delete | — | Out of scope |
| Authenticated GETs (section 4) | none found | public keys only (cache-aside) | read only | Each request reloads the principal (SELECT) |
| Any request | — | — | — | One `http` log line in `scratchpad\tt026\demo-api.log` (method, route, status, ms; no headers, no body, no token) |

Expiry: a refresh token that is never revoked stays valid for 30 days. An access token is valid for 15 minutes and cannot be revoked by logout. Only a `token_version` bump (password change, suspension) or a demo API restart (new JWT secret) invalidates it.

## 6. Risks and prerequisites

| # | Risk | Mitigation |
|---|---|---|
| R1 | Login writes `refresh_tokens` rows in `temantumbuh_demo` | Expected and accepted only with approval. The before/after comparison must explain each new row: +1 per successful login; with an immediate logout the row is kept but `revoked_at` is set |
| R2 | Token handling: the main session must not see passwords; tokens must not be printed | Human-run login (section 7). Only the access token reaches the main session, through a scratchpad file, never printed; the refresh token is revoked at once |
| R3 | Failed-login lockout (10 per email per about a minute, in memory) and IP limit (10 burst, then 1 per 6 s) | Run at most one login per account; a typo in the password costs one attempt |
| R4 | Access token expires after 15 min | Run each role's GET batch right after its login; on `TOKEN_EXPIRED` the human logs in again (new row, recorded) |
| R5 | Refresh-token reuse revokes the whole family | Do not call `/auth/refresh` during GET testing |
| R6 | Admin GETs expose personal data of all demo users (emails, phone numbers, if any) | Report only counts and field names; mask emails in the report except the documented demo addresses |
| R7 | Download and file-content endpoints stream PDF/PNG files | Save to the scratchpad and check only size and magic bytes |
| R8 | Web Teacher/Admin dashboards: the Next.js BFF is configured with `API_BASE_URL=http://localhost:8080` (primary) | Teacher/Admin tests in this task go only through `curl` to 8081; the web is not pointed at the demo |
| R9 | Android: `local.properties` targets `127.0.0.1:8080`, and the phone was not connected to adb at audit time; there is no `google-services.json`, so no FCM token is expected and the app should not call `POST /devices` | Android testing is a later, separate step (TT-026 plan step 5) |
| R10 | Testing via the Android app may trigger writes the GET-only scope forbids: opening a notification (`POST /notifications/:id/read`), starting learning (`POST /learning/sessions`), logout | Android testing gets its own approval with an explicit list of allowed writes |
| R11 | Step 2 GET write scan is heuristic | Before/after snapshots of all stores around every round |

Prerequisites:
1. The demo API is still running (PID 4756) with the same JWT secret.
2. Fresh "before" snapshots (`scratchpad\tt026\snap-all.ps1`).
3. The human is at the PC to type each password, hidden.
4. Approval of the login method in section 7 (it adds a helper script in the scratchpad).

## 7. Proposed login method (needs approval; not created yet)

A PowerShell helper in the scratchpad (outside the repository). The human runs it in their own terminal, once per account.

1. It asks for the email (shown) and the password (`Read-Host -AsSecureString`, hidden).
2. It sends `POST http://127.0.0.1:8081/api/v1/auth/login`, and only to 8081 (hard-coded; it refuses any other host or port).
3. It writes **only the access token** to `scratchpad\tt026\tokens\<role>.token`, with an ACL for the current user only. It prints only the role, the user id and the expiry, never the token.
4. It immediately calls `POST /auth/logout` with the refresh token, so the refresh token is revoked and never stored. The access token stays usable for the 15-minute window.
5. It clears the password and the refresh token from memory variables.

The main session then sends the GET requests with `Authorization: Bearer` read from that file, without printing it, and deletes the token files after each role's batch.

Net database effect per account: one `refresh_tokens` row with `revoked_at` set.

Alternative without any helper: the human runs the authenticated GETs themselves and shares only status codes and counts. That is slower, and the evidence is weaker.

## 8. Recommended test order

1. Before snapshots of all stores.
2. **Negative tests without login (no writes):** each protected group with no token returns 401 `UNAUTHENTICATED`; one invalid bearer string returns 401 "Token tidak valid".
3. **PARENT rina:**
   - log in (+1 `refresh_tokens` row, revoked at once);
   - `/me`, `/me/orders`, `/me/library`, `/me/subscription(s)`, `/me/bookings`, `/notifications`, `/notifications/unread-count`, `/notifications/preferences`, `/learning/sessions` (8), one `/learning/sessions/:id`, `/simulation/config`, one `/materials/:id` with `access`, one `/materials/:id/download` of an owned material;
   - role checks: `/teacher/dashboard` returns 403, `/admin/dashboard` returns 403.
4. **PARENT budi:** same list (subscription ACTIVE); a subscription download of an eligible APPROVED material; `/learning/sessions/:id` of a rina session returns 404 (ownership).
5. **PARENT sari:** empty states.
6. **PARENT dodi:** login with the correct password returns 403 `ACCOUNT_SUSPENDED`, and no row is written.
7. **TEACHER ani:** all `/teacher/*` GETs; `/me` with `teacher_profile`; `/me/orders` returns 403; `/admin/dashboard` returns 403.
8. **TEACHER dimas:** `/me` (verification PENDING); `/teacher/*` returns empty lists.
9. **ADMIN:** all `/admin/*` GETs (counts only); `/me/orders` returns 403.
10. After snapshots and comparison. Expected differences: `refresh_tokens` +1 row per successful login (all with `revoked_at` set), Redis db1 cache keys. Nothing else in any store.
11. QA record in `docs/qa/`; delete the token files.

## 9. Actions that need explicit approval

| Action | Why |
|---|---|
| Creating the login helper script in the scratchpad (section 7) | New tool that sends POST requests |
| Each `POST /auth/login` (per account) | Writes `refresh_tokens` |
| Each `POST /auth/logout` | Updates `refresh_tokens` |
| Storing access tokens in the scratchpad (short-lived, user ACL, deleted after use) | Credential on disk |
| `POST /auth/refresh` | Rotation; reuse revokes the family |
| `POST /auth/register/*`, `PATCH /me`, `POST /me/password` | Creates or changes accounts |
| Any other POST/PUT/PATCH/DELETE (orders, bookings, notifications read, devices, reports, simulation, learning sessions, admin actions) | Changes demo data |
| Running authenticated tests from the Android app | Implicit writes (R10) |
| Pointing Android or the web BFF at the demo API (`local.properties`, `adb reverse`, web `.env.local`) | Configuration change |
| Restarting or stopping the demo API | Invalidates all demo access tokens (new JWT secret) |

Nothing in this list was done during this audit.
