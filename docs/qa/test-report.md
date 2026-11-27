# TemanTumbuh test report (2026-10-22)

Every result below was produced by a command actually run in this workspace (Windows, Go 1.26.10, Node 24, JDK 17, Android SDK 35). Logs were written to `.tools/`.

## Summary

| Area | Command | Result |
|---|---|---|
| Backend vet | `go vet ./...` | clean |
| Backend vulnerabilities | `go run golang.org/x/vuln/cmd/govulncheck@latest ./...` | 0 reachable vulnerabilities (after toolchain go1.26.10 + quic-go v0.59.1) |
| Backend tests | `go test ./... -count=1 -v` | **29 passed, 0 failed** (19 integration tests on real PostgreSQL 16, 10 unit tests) |
| Web unit/component | `npx vitest run` | **72 passed, 0 failed** (8 files) |
| Web static checks | `npx tsc --noEmit`, `npm run lint` | clean |
| Web build | `npm run build` | success, 35 routes |
| Web dependencies | `npm audit --omit=dev` | 0 vulnerabilities |
| Android unit + contract | `gradlew testDebugUnitTest` | **61 passed, 0 failed** (incl. 18 contract tests with JSON captured from the live API) |
| Android build | `gradlew assembleDebug` | success (`app-debug.apk`) |
| Live stack smoke (E2E) | `e2e/smoke.ps1` against real API + Next.js BFF + embedded PostgreSQL + Redis | **31 passed, 0 failed** |

## Backend integration tests (real PostgreSQL)

| Test | Verifies |
|---|---|
| TestAuthRegisterLoginRefreshRotation | registration, duplicate email, validation, wrong password, refresh rotation, reuse → family revoked |
| TestRoleAuthorizationIsServerSide | Parent/Teacher blocked from other roles' APIs; no public admin registration |
| TestPasswordChangeAndSuspensionInvalidateTokens | token version bump, suspension blocks tokens and login, reactivation |
| TestLastAdminCannotBeSuspended | last-admin protection |
| TestMaterialModerationWorkflowAndOwnership | DRAFT→PENDING→REJECTED→PENDING→APPROVED, unverified teacher blocked, cross-teacher edits 404, sniffed uploads (disguised exe 415), notifications, audit |
| TestCatalogCacheInvalidationOnUnpublish | catalog cached in Redis, invalidated on unpublish |
| TestLearningContentCacheAndRedisOutage | admin content edit visible after invalidation; API works with Redis disabled |
| TestMaterialPurchaseWebhookIdempotentAndEntitlement | server-side price, invalid signature 403, unknown order 404, amount mismatch 422, pending → settlement, duplicate and out-of-order webhooks, entitlement exactly once, commission math, teacher sale notification, download access per parent, re-purchase blocked, refund flow revokes access and voids commission |
| TestPaymentExpiredCancelledAndFailed | expire / cancel / deny / capture+deny, local cancel, reconciliation via status check, Midtrans outage → 502 and FAILED order |
| TestSubscriptionActivationAndExpiry | challenge does not activate, capture+accept activates, subscription-only access, expiry removes access immediately, worker + notification |
| TestBookingConcurrencyPreventsDoubleBooking | 8 concurrent bookings of one slot → exactly 1 created; non-generated times rejected |
| TestConsultationPaymentFlowAndLatePaymentRefund | hold expiry, late payment → SLOT_UNAVAILABLE + refund, cross-user 404, https meeting link, commission pending until completion, parent cancel → refund + void + teacher notification |
| TestNotificationCenterAccessAndReadState | recipient isolation, dedupe, unread count, read, read-all, pagination |
| TestOutboxDeliveryInvalidTokensAndFallback | FCM not configured → SKIPPED (never SENT), invalid token removed, preference off, retry then FAILED, logout removes device token |
| TestSimulationIsLabelledAndValidated | mode SIMULATED + disclaimer, label→content mapping, invalid labels 422, session isolation, admin disable → 409, MongoDB down → 503 |
| TestWebhookNeverTrustsUnsignedPayloadFields | review F-02 regression |
| TestPayoutRecomputedAfterRefund | review F-03 regression |
| TestLoginThrottledPerAccount | review F-05 regression |
| TestCancelUnpaidBookingCancelsOrder | review F-09 regression |

Unit: Midtrans status mapping, monotonic transitions, amount matching, signature, Midtrans HTTP client (`httptest`), FCM error classification, cache hit/miss/TTL/prefix invalidation/Redis down, storage path traversal, config safety checks.

## Live stack smoke (`e2e/smoke.ps1`)

Stack: `go run ./cmd/devstack` (embedded PostgreSQL 16 + dev Redis), `tt-api.exe` (real binary, migrations at startup), `next start` (production build), seeds `reference`, `admin`, `demo`. 31/31 checks passed, including: readiness, parent registration, seeded learning content ("Satu gajah!"), Redis cache hits, simulated gesture labelled SIMULATED, role blocks, honest 503 for MongoDB/Midtrans, BFF login with httpOnly SameSite cookies and no token in the body, proxy role enforcement, blocked `auth/*`, cross-site POST rejected, teacher create → upload (PDF accepted, disguised exe rejected) → submit → admin approve via BFF → visible in marketplace with per-parent access, unpaid download denied, persisted teacher notification, audit log, logout.

## Workflow coverage (Part 17.4)

| # | Workflow | Status |
|---|---|---|
| 1 | Parent registers and logs in | Verified (integration + live) |
| 2 | Teacher applies, Admin verifies | Verified (integration) |
| 3–5 | Teacher uploads, Admin approves, appears in marketplace | Verified (integration + live through the web BFF) |
| 6–9 | Midtrans payment → notification → statuses → entitlement | Verified with signed notifications and a test provider; **real Sandbox not run (no keys)** |
| 10 | Parent in-app notification | Verified |
| 11 | FCM push delivered | **Not verified** (no Firebase credentials); SKIPPED status verified |
| 12–13 | Teacher sales notification, earnings from records | Verified |
| 14–15 | Booking, conflicts prevented | Verified (incl. concurrency) |
| 16–17 | Subscription activates; expiry removes access | Verified |
| 18 | Cache invalidation reflects content changes | Verified |
| 19 | AI simulation without real AI | Verified |
| 20 | No cross-user data access | Verified for orders, bookings, materials, notifications, sessions |

## Not run / limitations

- Midtrans Sandbox end-to-end (needs Sandbox keys and an HTTPS tunnel): steps in `docs/setup/midtrans-sandbox.md`.
- FCM delivery (needs `google-services.json` and a service account).
- MongoDB-backed learning sessions against a real MongoDB (covered by the in-memory store in tests; the Mongo implementation compiles but was not run against a server here).
- Android instrumented/Compose UI tests and manual device testing (no emulator).
- Browser-driven E2E (Playwright) for the web UI; the live smoke test exercises the BFF and pages over HTTP, not rendered interactions.
- Accessibility: contrast ratios were computed; full WCAG validation needs manual testing with TalkBack/screen readers.
