# Security review — 2026-10-22

Reviewer: temantumbuh-reviewer. Scope: backend auth/routing/users, authorization and IDOR across `backend/internal/app`, uploads and storage, payments (Midtrans, commerce, finance), consultations, notifications, cache, config/secrets/logging, web BFF (`web/src/app/api/*`, `web/src/lib/{bff,auth}`, `web/src/proxy.ts`), and privacy. I did not change any application code.

## Tooling run

| Command (cwd) | Result |
|---|---|
| `go vet ./...` (`backend`) | Exit 0, no findings. |
| `go run golang.org/x/vuln/cmd/govulncheck@latest ./...` (`backend`) | Exit 3. **33 reachable vulnerabilities**: 32 in the Go **standard library** of the toolchain in use (`go1.26.0`; fixes span go1.26.1 … go1.26.10, affecting `net/http`, `crypto/tls`, `crypto/x509`, `net/url`, `net/textproto`, `net/mail`, `html/template`, `encoding/asn1`, `encoding/xml`, `archive/tar`, `net`), plus 1 in `github.com/quic-go/quic-go@v0.59.0` (GO-2026-5676, fixed in v0.59.1; indirect via gin). 14 more in imported packages and 2 in required modules are not called. See F-01. |
| `npm audit --omit=dev` (`web`) | `found 0 vulnerabilities`. |
| Secret scan with `Select-String` over `backend/`, `web/`, `android/` (excluding node_modules/.next/build/.gradle/storage) for `Mid-server-…`, `BEGIN … PRIVATE KEY`, `password=`, `JWT_SECRET=`, `"private_key"`, `AIza…` | No real secrets are committed. Hits are only the placeholder in `backend/.env.example`, the test key `SB-Mid-server-TESTKEY` in `harness_test.go`, and UI/validation code. No `.env`, keystore, `google-services.json`, or service-account files are present. The workspace is not a git repo, so I could not check `.gitignore` coverage with `git check-ignore`. |

## Findings

### F-01 — High — Toolchain has 32 reachable stdlib CVEs; quic-go is outdated
- **Where:** `backend/go.mod` (`go 1.26.0`, no `toolchain` line); installed `go version go1.26.0`. Indirect `github.com/quic-go/quic-go v0.59.0`.
- **Issue:** govulncheck finds 32 reachable stdlib vulnerabilities. Many are in `net/http`, `crypto/tls`, and `crypto/x509`, which the API server, the Midtrans/FCM clients, and Redis URL parsing all use. quic-go GO-2026-5676 is reachable through gin.
- **Impact:** These hit the internet-facing HTTP server and the outbound TLS clients that handle payment status. Several are DoS or parsing/verification bugs.
- **Fix:** Build with the latest go1.26 patch release (≥ go1.26.10). Add `toolchain go1.26.10` (or newer) to `go.mod` and pin the same version in CI and the Dockerfile. Run `go get github.com/quic-go/quic-go@v0.59.1 && go mod tidy`, then re-run govulncheck until it reports 0 reachable vulnerabilities.
- **Owner:** temantumbuh-backend

### F-02 — Medium — Webhook falls back to payload fields the signature does not cover
- **Where:** `backend/internal/app/commerce.go:716-721` (`midtransNotification`).
- **Issue:** The Midtrans signature is `SHA512(order_id+status_code+gross_amount+server_key)`. It does **not** cover `transaction_status`, `fraud_status`, or `transaction_id`. The handler re-checks with the Status API but falls back to the notification body in two cases: when the Status API errors, and when it returns `ErrTxNotFound`, where Midtrans itself says the transaction does not exist. In those cases a replayed notification with valid `order_id`/`status_code`/`gross_amount`/`signature_key` and an edited `transaction_status` is applied. For example, `status_code` 200 is shared by `settlement`, `capture`, `cancel`, and `refund`. The `dedupe_key` includes `transaction_status`, so the edited replay counts as a new event.
- **Impact:** Anyone who obtains one genuine signed notification (logs, proxy, misdirected `X-Override-Notification`) could flip an order to PAID or REFUNDED during a Status API outage, which grants entitlements or revokes access. Exploiting this needs a leaked notification, so I rate it Medium rather than High. It also departs from the rule that a server-side status check is authoritative.
- **Fix:** Use the Status API result only. If it errors, respond 5xx (Midtrans retries) and let `ReconcilePayments` pick the order up. If it returns not-found, record the event as `applied=false` and do nothing. Keep signature verification as the gate for even calling the Status API.
- **Owner:** temantumbuh-backend

### F-03 — Medium — Pending payout pays out commissions that a refund has already voided
- **Where:** `backend/internal/app/finance.go:358` (payout amount fixed at creation), `finance.go:414` (process); voiding at `commerce.go:665` (`onRefunded`) and `consultations.go:600` (`cancelBookingTx`).
- **Issue:** `adminCreatePayout` totals `EARNED` commissions and stores `payouts.amount`. If one of those orders is refunded, or its booking cancelled, before the payout is processed, the commission goes to `VOID` but keeps its `payout_id`. `decidePayout(process)` then marks the payout `PROCESSED_SIMULATED` at the original amount and only flips the remaining `EARNED` rows. No `REFUND_AFTER_PAYOUT` alert fires because the commission was never `PAID_OUT`.
- **Impact:** The ledger becomes inconsistent: the payout amount is larger than the sum of its `PAID_OUT` commissions, and the teacher is told they were paid for a refunded sale. Payouts are simulated today, but this becomes real money loss once payouts are wired to a provider.
- **Fix:** Inside the process tx, recompute `SELECT sum(net_amount) … WHERE payout_id=$1 AND status='EARNED' FOR UPDATE` and update `payouts.amount` (reject if it is 0). Alternatively, block voiding a commission whose `payout_id` is set to a PENDING payout and detach it (`payout_id=NULL`) when voiding. Add a test: create payout → refund one order → process payout → assert amount equals the sum of PAID_OUT.
- **Owner:** temantumbuh-backend (with temantumbuh-database if a CHECK/trigger is preferred)

### F-04 — Medium — Open redirect after login via backslash path
- **Where:** `web/src/lib/auth/route-access.ts:58` (`safeNextPath`), used at `web/src/app/(auth)/login/login-form.tsx:73`.
- **Issue:** The check only rejects `//`. `"/\evil.example"` and `"/\t/evil.example"` pass and are given to `window.location.assign`. Verified with Node's WHATWG URL parser: `new URL('/\\evil.example/x','https://app.test')` gives `https://evil.example/x`, and the tab variant gives `https://evil.example/`. Browsers resolve these the same way.
- **Impact:** A phishing link `/login?next=/%5Cevil.example` takes a Teacher or Admin to an attacker page right after a real login. That page can then show a fake "session expired, re-enter password" form.
- **Fix:** Resolve and compare the origin: `const u = new URL(next, location.origin); if (u.origin !== location.origin) return home;` and then use `u.pathname + u.search`. Or reject any `\`, control or whitespace characters, and `/\` prefixes. Add the two cases above to `auth.test.ts`.
- **Owner:** temantumbuh-web

### F-05 — Medium — Auth rate limit is keyed on the BFF's IP, so all web users share one bucket
- **Where:** `backend/internal/app/server.go:65` (auth limiter, 10 burst then 1 per 6 s) and `server.go:315` (key = `RemoteAddr`). `SetTrustedProxies(nil)` is correct on its own, but every web login, register, and refresh (including the BFF's background refresh in `web/src/lib/auth/refresh.ts` and `web/src/proxy.ts`) reaches the backend from the Next.js server's IP.
- **Issue:** All Teachers and Admins on the web share one token bucket for `/auth/*`. An unauthenticated attacker can POST to `/api/auth/login` repeatedly and exhaust it. Normal load can also exhaust it once there are more than about 10 concurrent token refreshes. There is also no per-account throttle, so a botnet that hits the backend directly gets 600 guesses per hour per IP.
- **Impact:** Web logins and refreshes return 429. The BFF then clears the session (`clearSession`), so everyone is logged out. This is a cheap denial of service against all staff accounts.
- **Fix:** (1) Have the BFF send the client IP in a header authenticated by a shared secret (`X-TT-Client-IP` plus `X-TT-BFF-Key` from env). The backend trusts that header only when the secret matches, and otherwise uses `RemoteAddr`. (2) Exempt `/auth/refresh` from the strict login bucket or give it its own larger per-token limit. (3) Add a per-email failed-login limiter. The in-memory limiter also only works per replica; document that or move it to Redis (rate-limit state is not authorization, so Redis is acceptable here).
- **Owner:** temantumbuh-backend + temantumbuh-web

### F-06 — Low — `.env.example` JWT placeholder passes validation
- **Where:** `backend/.env.example:13`, `backend/internal/config/config.go:104`.
- **Issue:** `replace-with-a-long-random-secret-at-least-32-chars` is longer than 32 characters, so a deployment that copies `.env.example` starts up with a publicly known HS256 secret.
- **Impact:** Anyone could forge an access token. The token version check requires a matching `ver`, but `ver` starts at a guessable value, so the check does not stop this. That would mean full account takeover, including Admin. I rate it Low only because it requires a misconfigured deploy.
- **Fix:** In `Load()`, refuse secrets that contain `replace-with` or equal the example value whenever `APP_ENV != development`. Consider requiring at least 48 bytes of entropy in production.
- **Owner:** temantumbuh-backend

### F-07 — Low — Private uploads are rendered inline without a sandbox CSP
- **Where:** `backend/internal/app/uploads.go:102` (`streamFile`); inline at `materials.go:253` (preview, public), `materials.go:688` (teacher/admin file content), `teachers.go:378` (verification document).
- **Issue:** Teacher-uploaded PDFs are served `inline`. Through the BFF they are on the same origin as the Admin dashboard. `nosniff` is set by the backend and by `next.config.ts`, and MIME types are sniffed and allowlisted, so HTML/SVG cannot be uploaded. However, PDFs (and any future type) render in the dashboard's origin with no CSP.
- **Impact:** This is defence in depth only. I found no exploitable path, and PDF JavaScript in Chromium and Firefox viewers has no DOM access. It is worth closing before more types are added.
- **Fix:** On `streamFile` responses, add `Content-Security-Policy: sandbox; default-src 'none'; style-src 'unsafe-inline'; plugin-types application/pdf` (or simply `sandbox`) and `Cross-Origin-Resource-Policy: same-origin` for private keys. Add `content-security-policy` to `FORWARD_RESPONSE_HEADERS` in `web/src/lib/bff/proxy-core.ts` so the BFF passes it through.
- **Owner:** temantumbuh-backend + temantumbuh-web

### F-08 — Low — Teacher can self-award consultation earnings via NO_SHOW
- **Where:** `backend/internal/app/consultations.go:860` (`finishBooking`, both COMPLETED and NO_SHOW move the commission PENDING→EARNED).
- **Issue:** The teacher alone decides NO_SHOW after `end_at` and is credited immediately. The parent can only file a report.
- **Impact:** A teacher can collect payment for a session that never happened. This is a business-integrity risk, not an access-control one.
- **Fix:** For NO_SHOW, keep the commission `PENDING` for a dispute window (for example 72 h, via a platform setting) and let a worker promote it if no report is filed. At minimum, notify Admins on NO_SHOW.
- **Owner:** temantumbuh-backend (rule to be confirmed by temantumbuh-architect)

### F-09 — Low — Parent cancelling a PENDING_PAYMENT booking leaves the Snap checkout payable
- **Where:** `backend/internal/app/consultations.go:671`.
- **Issue:** The booking becomes CANCELLED but the order and Snap token stay PENDING. If the parent pays anyway, `fulfilConsultation` falls into the slot-unavailable path and opens a refund. Money is not lost, but every such payment needs a manual refund. Related: `ReconcilePayments` (`workers.go:94`) only re-checks `PENDING` orders. A late capture on a locally `CANCELLED` or `EXPIRED` order therefore depends entirely on the webhook arriving.
- **Fix:** In this branch, call `s.Pay.Cancel` after commit (as `cancelOrder` does) and apply `cancel`. Extend reconciliation to `CANCELLED` and `EXPIRED` orders that have a `snap_token`, for 24 h after expiry.
- **Owner:** temantumbuh-backend

### F-10 — Low — Concurrent subscription fulfilments can overlap periods
- **Where:** `backend/internal/app/commerce.go:580` (`fulfilSubscription`).
- **Issue:** The stacking start (`GREATEST(now(), max(ends_at))`) is read without locking the parent's subscriptions. Two subscription orders paid at the same moment (different order rows, so different locks) both start at `now()`.
- **Impact:** The parent loses paid days. This is integrity only, not access.
- **Fix:** Take `SELECT … FROM users WHERE id=$parent FOR UPDATE` (or `pg_advisory_xact_lock(hashtext(parent_id))`) before computing `start`.
- **Owner:** temantumbuh-backend

### Noted, not raised as findings
- `registerDevice` (`notifications.go:165`) re-binds an FCM token to whoever registers it. This needs knowledge of a victim's FCM token and is acceptable for a device that changed hands.
- The BFF refresh grace cache (`web/src/lib/auth/refresh.ts`) returns new tokens to any caller presenting the old refresh token within 15 s. That requires the token to be already compromised, and the design is documented.
- `isSameOrigin` (`web/src/lib/bff/http.ts:24`) trusts `x-forwarded-host`. A cross-site browser request cannot set that header, so this is fine while Next.js sits behind a proxy that overwrites it. Make sure the reverse proxy does overwrite it.

## Verified as sound (spot-checked in code)
- **Auth:** HS256 is pinned with an issuer check. Each request loads the principal from PostgreSQL and checks role, status, and `token_version`. Refresh rotation uses `FOR UPDATE`, and reuse revokes the token family (the commit happens because the tx returns nil before the error is raised). A password change and an admin suspend both bump `token_version` and revoke refresh tokens. Login uses a dummy bcrypt hash to equalise timing for unknown emails. The last active Admin cannot be suspended.
- **IDOR:** Orders (`loadOrder` with `parent_id`), refunds, bookings (`bookingAction` and `getBooking` role and owner checks), materials (`ownedMaterialStatus`, `teacherMaterial`, `fileContent` owner check), `materialDownload` (Admin, owning Teacher, entitled Parent, or active-subscription Parent), notifications and read state (`user_id` filter), devices, learning sessions (Mongo filters by `parent_id`), and earnings and payouts (`teacher_id = me`) all enforce ownership. Admin routes sit behind `RequireRole(ADMIN)`.
- **Uploads:** Size is checked before and during the read (body `MaxBytesReader` at 52 MB). Type is sniffed with `mimetype` against a per-kind allowlist. Storage keys are random hex and validated by regex (`ValidKey`), so path traversal is not possible. Original names are only used through `mime.FormatMediaType`. Private files are `no-store`. `publicFile` only serves `public/` image extensions.
- **Payments:** Prices come from the DB. The signature is compared in constant time. Gross amount is checked with a mismatch alert. Transitions are monotonic (`CanTransition`). The payment and order rows are locked (`FOR UPDATE OF o, p`). Fulfilment is idempotent through unique constraints. A double purchase triggers an automatic refund request. Snap tokens are hidden once the order is no longer payable. The server key is only on the backend and is never logged.
- **Consultations:** A GiST exclusion constraint (`bookings_no_overlap`) plus savepoints in fulfilment and reschedule prevent double booking. The requested slot is checked against generated availability.
- **Notifications:** The outbox is written in the business tx with `(user_id, dedupe_key)` uniqueness. Tokens are never logged; only `user_id` is.
- **Cache:** Only public data is cached (catalog, approved material detail with `RejectionReason` cleared, verified teacher profile, plans, categories, simulation config). Entitlements, subscriptions, and slots are always read from PostgreSQL. Redis errors degrade to misses.
- **Web:** Tokens live only in httpOnly, SameSite=Lax cookies (`Secure` in production). The browser receives only `user`. The proxy blocks `auth/*`, `payments/*`, and `..`, forwards an allowlist of headers (no cookies), uses `redirect: "manual"`, and checks same-origin on unsafe methods. Parent web logins are revoked immediately. The `/api/auth/clear` reason parameter is allowlisted.
- **Privacy and AI:** There are no child tables or columns. Simulation takes only a label, with no image upload or storage, and responses carry `mode` and `disclaimer`. The Admin user view returns counts only, not parent learning activity. Android release builds are HTTPS-only and debug logging is `BASIC`.

## Verdict
**Changes required.** Before release: F-01 (toolchain upgrade), F-02 (webhook trust), F-03 (payout integrity), F-04 (open redirect), and F-05 (shared rate-limit bucket). F-06 to F-10 can follow as tracked follow-ups.

## Resolution (2026-10-22, temantumbuh-backend / temantumbuh-web)

| Finding | Fix | Verification |
|---|---|---|
| F-01 | `toolchain go1.26.10` in go.mod; quic-go v0.59.1 | govulncheck: 0 reachable vulnerabilities |
| F-02 | Webhook applies only the Get Status API result; not-found → ignored, error → 503 | `TestWebhookNeverTrustsUnsignedPayloadFields` |
| F-03 | Payout amount recomputed from EARNED commissions under lock at processing; voided ones detached | `TestPayoutRecomputedAfterRefund` |
| F-04 | `safeNextPath` resolves with the URL parser and rejects backslash/control characters | `auth.test.ts` new cases |
| F-05 | Per-client key (BFF-forwarded IP trusted only with `BFF_SHARED_SECRET`), separate refresh bucket, per-account failed-login limiter | `TestLoginThrottledPerAccount`, `client-ip.test.ts` |
| F-06 | Placeholder / short JWT secrets rejected outside development | `config_test.go` |
| F-07 | `Content-Security-Policy: sandbox` + CORP on streamed files; BFF forwards both headers | live smoke (uploads), code review |
| F-08 | NO_SHOW commission held 72 h (ADR 0005), Admins notified, release worker | code + ADR; no dedicated test |
| F-09 | Cancelling an unpaid booking cancels its Midtrans checkout; reconciliation also re-checks CANCELLED/EXPIRED orders with a Snap token for 24 h | `TestCancelUnpaidBookingCancelsOrder` |
| F-10 | Parent row locked before computing subscription start | code review; no concurrency test |

Verdict after fixes: **Approve with follow-ups** (follow-ups: run the Midtrans Sandbox and FCM checks with real credentials; add a concurrency test for F-10).
