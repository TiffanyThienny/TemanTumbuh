# ADR 0017: Android debug-only demo mode with local simulated state

Status: accepted (2026-11-29, human approval in TT-027: "Ya, debug saja": local simulation only in the debug build, recorded in an ADR).

## Context
- TT-027 implements the selected Parent app design: Design A Minimalist as the base, with Design B illustrations on the learning screens. The demo has to run end to end against the demo API on port 8081 (TT-026), which serves reads for Rina's demo data.
- Several flows have no safe server path in a demo:
  - purchases (Midtrans);
  - bookings, cancellations and reschedules;
  - learning-session writes;
  - the child profile (ADR 0007, TT-007, not yet in the API).
- Mutating requests against the demo API need separate approval (TT-026).
- CLAUDE.md invariants: an entitlement is granted only after verified payment, a client redirect never proves payment, and the payment flow is a protected contract (HANDOFF_PROTOCOL §7).

## Decision
- **Debug only.** Demo mode exists only in the `debug` build type. Its implementation lives in `android/app/src/debug/`. The `release` source set gets a no-op implementation that reports demo mode as unavailable. The simulation orchestration in `main` (hybrid services, demo screens) still compiles into release but is unreachable there: with `DemoMode.Disabled` every simulate call fails with `DEMO_DISABLED`, and the Room store, seed and write guard exist only in debug. `BuildConfig.DEMO_MODE` is `false` for release.
- **Reads from the demo API.** Reads (`GET`) use the existing repositories. For lists without server parameters (date range, sort), filtering and sorting are client-side only.
- **Simulated writes stay local.** They are stored in a separate Room database (`temantumbuh_demo.db`), never in the learning cache, never in the token store, and never sent to any server. This covers:
  - simulated orders (code prefix `SIM-`);
  - the entitlements derived from them;
  - simulated bookings, cancellations and reschedules;
  - local learning progress;
  - local child profiles.
- **Write guard.** In demo mode an OkHttp interceptor (debug source set) refuses every non-`GET` request except `auth/login`, `auth/refresh` and `auth/logout`. It returns a local error without contacting the network. Only POST to those exact paths is allowed. The allowed auth calls still change server-side session rows (refresh tokens, device tokens), as any login does; no business data is ever changed.
- **Honest labels:**
  - every simulated item is labelled "Simulasi";
  - purchase and booking screens show "Mode Demo · tanpa pembayaran sungguhan";
  - a material owned only through a simulated purchase cannot be downloaded from the server, and the app says so;
  - the Object Detection simulation keeps "Simulasi AI · Mode Demo" and its disclaimer.
- **Merge rule:** server data wins for anything the server knows. Local simulated records are added on top and never overwrite or hide a server record. "Owned" means owned on the server, or a local simulated purchase shown as "Simulasi".
- **Child profile.** The local child profile follows ADR 0007's data rules:
  - nickname, birth year and learning needs only;
  - no photo;
  - no full date of birth;
  - estimated age 0–7 for a new profile.

  It is not an account and stays on the device.
- **Reset.** Akun offers "Reset data demo", which clears only `temantumbuh_demo.db`.
- **Owner scope.** Demo data belongs to the logged-in Parent account, not the device. The store records its owner user ID; it is cleared and reseeded on logout, on session expiry and when a different user logs in (review M-1, 2026-11-30).
- **Debug switch.** `temantumbuh.demoMode` (default `true`) turns demo mode off in a debug build so real write flows can be tested there.

## Consequences
- The real payment and booking flows are unchanged in release builds. Midtrans, webhooks and entitlement rules on the backend are untouched.
- Backend, API contract, schema, seeds and web are unaffected. No contract fixture changes.
- Demo data can disagree with the server after a demo API restart or reseed. Reset clears the local layer.
- When TT-007 (child profiles) ships server-side, the local profile store is replaced by the API, not migrated.

## Amendment (2026-11-30, TT-029, human instruction: "pembayaran ... benar-benar terhubung dengan Midtrans, bukan simulasi pembayaran lokal")
- **Payments are no longer simulated.** In demo mode, material purchases, the monthly plan and new consultation bookings use the real server flow against the demo API:
  1. `POST /bookings` (new consultation bookings only);
  2. `POST /orders`;
  3. the Snap `redirect_url` in a Custom Tab;
  4. `POST /orders/{id}/refresh-status` on every return.

  The backend confirms status only from a signature-verified notification or its own Get Status call. A return from Snap never counts as payment.
- **Write guard.** The allow-list is extended with exactly `POST` `orders`, `orders/{id}/refresh-status`, `orders/{id}/cancel` and `bookings`, on the API root, host and port (`DemoWriteGuardPolicy.PAYMENT_WRITE_PATTERNS`). Everything else stays refused: refund requests, booking cancel, reschedule and review, learning sessions, profile and notification writes.
- **Midtrans keys.** Sandbox only, on the backend, never in the app. The demo API gets them only through `demo-api.ps1 -MidtransSandbox`. Without keys, checkout returns 503 `PAYMENT_NOT_CONFIGURED`, and the app shows that payment is not active.
- **Still local:** existing `SIM-` orders and simulated bookings (kept and labelled, cleared by "Reset data demo"), cancellation and reschedule of bookings, learning progress, child profiles.
- **Consequence:** payment rows are now written to `temantumbuh_demo`. Nothing is deleted or reset. The TT-026 rule that writes to the demo API need separate approval is lifted for these payment endpoints only.
