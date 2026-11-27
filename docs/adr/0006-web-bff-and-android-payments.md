# ADR 0006: Web BFF with httpOnly cookies; Android checkout via Custom Tabs

Status: accepted (2026-10-22)

Decision:
- Web (Teacher/Admin): Next.js route handlers act as a BFF. Tokens are stored only in httpOnly, SameSite=Lax cookies (Secure in production); the browser calls `/api/proxy/*`, which forwards an allow-list of headers, blocks `auth/*` and `payments/*`, checks same origin on unsafe methods, and refreshes once on `TOKEN_EXPIRED`. Route guards in `src/proxy.ts` are UX only.
- Parents cannot use the web: a parent web login is revoked immediately.
- Android: tokens encrypted with an Android Keystore AES-GCM key. Checkout opens the backend-created Snap `redirect_url` in Chrome Custom Tabs; on return the app calls `POST /orders/{id}/refresh-status` and shows only the server status.

Open compliance item: selling digital goods inside an app distributed via Google Play may require Google Play Billing. A policy review and decision is required before a Play release (see `android/README.md`). Until then, Midtrans checkout is for Sandbox/testing distribution.
