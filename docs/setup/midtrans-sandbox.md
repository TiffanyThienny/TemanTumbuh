# Midtrans Sandbox setup

The backend integrates Midtrans Snap (create transaction) and the Core API (Get Status, Cancel) over HTTPS in `backend/internal/payment/midtrans.go`. Sources: [Snap backend integration](https://docs.midtrans.com/reference/backend-integration), [HTTP notification / webhooks](https://docs.midtrans.com/docs/https-notification-webhooks), [handling notifications and signature key](https://docs.midtrans.com/reference/handle-notifications), [Get transaction status](https://docs.midtrans.com/reference/get-transaction-status). Content was rephrased for compliance with licensing restrictions.

## 1. Account and keys

1. Create an account at https://dashboard.sandbox.midtrans.com and switch the environment to **Sandbox**.
2. Settings → Access Keys: copy the **Server Key** (`SB-Mid-server-...`) and **Client Key** (`SB-Mid-client-...`).
3. In `backend/.env`:
   ```
   MIDTRANS_SERVER_KEY=SB-Mid-server-xxxx
   MIDTRANS_CLIENT_KEY=SB-Mid-client-xxxx
   MIDTRANS_IS_PRODUCTION=false
   ```
   The server key stays on the backend. It is never sent to Android, the browser, or logs. The API refuses to start if a sandbox run gets a non-sandbox key or production mode gets a sandbox key.

## 2. Notification URL (Midtrans cannot reach localhost)

Expose the API through an HTTPS tunnel, for example:

```powershell
cloudflared tunnel --url http://localhost:8080      # or: ngrok http 8080
```

Then either:
- Dashboard → Settings → Payment → Notification URL: `https://<tunnel-host>/api/v1/payments/midtrans/notification`, or
- set `MIDTRANS_NOTIFICATION_URL=https://<tunnel-host>/api/v1/payments/midtrans/notification` (sent as `X-Override-Notification` on Snap requests).

Optional `MIDTRANS_FINISH_URL` sets the Snap "finish" redirect. A redirect is never treated as proof of payment.

## 3. How a notification is processed

1. Verify `signature_key = SHA512(order_id + status_code + gross_amount + ServerKey)` → 403 if invalid.
2. Re-query Midtrans Get Status for the authoritative latest state (falls back to the verified payload if the API is unreachable).
3. Lock the order + payment rows; check order id exists (404) and `gross_amount` equals the stored integer total (422 + Admin alert).
4. Insert a `payment_events` row with a dedupe key; duplicates are acknowledged without effect.
5. Apply the monotonic state machine (`PAID` is never downgraded; only `refund` follows `PAID`).
6. Fulfil exactly once in the same transaction: entitlement / subscription / booking, commission, notifications + outbox.

Status mapping: `capture`+`accept` and `settlement` → PAID; `capture`+`challenge`, `pending` → PENDING; `deny`, `failure`, `capture`+`deny` → FAILED; `cancel` → CANCELLED; `expire` → EXPIRED; `refund` → REFUNDED; `partial_refund` → stays PAID (event recorded).

Reconciliation: a worker re-checks PENDING orders older than 15 minutes every 5 minutes; parents can tap "Periksa Status" (`POST /orders/{id}/refresh-status`); Admins can run "Cek status ke Midtrans".

## 4. Sandbox test scenarios

1. Seed data and log in as a parent on Android (or call the API).
2. Create an order (`POST /api/v1/orders`) and open `payment.redirect_url`.
3. In Snap choose a method and complete it with the Midtrans Sandbox simulator (https://simulator.sandbox.midtrans.com) or sandbox test cards listed in the Midtrans docs.
4. Verify:
   - `GET /api/v1/orders/{id}` shows `PAID`, and `payment_events` contains a `WEBHOOK` row with `applied=true`.
   - The parent has an in-app notification `PAYMENT_SUCCESS`; the teacher has `MATERIAL_SOLD`.
   - Material download works only for the buyer.
5. Let an order expire (default 30 minutes, `PAYMENT_EXPIRY_MINUTES`) → `EXPIRED`, no entitlement.
6. Re-send a notification from the Midtrans dashboard → no duplicate entitlement/notification.

## 5. Refunds

Parents request a refund; Admin approves it in the web panel; the Admin then executes the refund in the Midtrans dashboard (method support varies). The order becomes `REFUNDED`, access is revoked, and the commission is voided only after Midtrans reports `refund` (webhook or reconcile). Approval alone never marks money as returned.

## 6. Consultation slot rule (ADR 0004)

A booking holds its slot for `booking_hold_minutes` (default 30) and the Snap expiry equals the hold. If a payment still succeeds after the hold lapsed and another parent took the slot, the booking becomes `CANCELLED` (`SLOT_UNAVAILABLE`), a refund request is opened, and the parent and Admins are notified.

## 7. Production readiness checklist

- [ ] Midtrans production account approved; production keys (`Mid-server-`, `Mid-client-`) stored in a secret manager, not in files in the repo.
- [ ] `APP_ENV=production`, `MIDTRANS_IS_PRODUCTION=true` (the API refuses production mode otherwise).
- [ ] Notification URL set to the production HTTPS domain; firewall allows Midtrans.
- [ ] Enabled payment methods reviewed; refund procedure documented for support staff.
- [ ] Google Play Billing policy review completed for digital goods sold in the Android app (see `android/README.md`); a compliance decision is recorded before release.
- [ ] Reconciliation worker monitored; alerts on `PAYMENT_DISCREPANCY` notifications.
- [ ] Legal: terms, refund policy, and privacy policy published.

## Testing without credentials

`go test ./...` covers signature verification, amount/order checks, duplicate and out-of-order notifications, all status transitions, refunds, subscription activation, and consultation late payment using a test-only provider mock and an `httptest` Midtrans server. These tests do not prove connectivity to Midtrans; the Sandbox scenarios above require real Sandbox keys and a tunnel.

## Demo API and Android debug app (TT-029)
The demo API (`127.0.0.1:8081`, `temantumbuh_demo`) gets Sandbox keys only through `docs/setup/scripts/demo-api.ps1 -MidtransSandbox` (see `docs/setup/local-development.md`, "Midtrans Sandbox on the demo API"). The Android debug demo build no longer simulates purchases. Material, monthly plan and new consultation bookings use:
1. `POST /bookings` (consultations only);
2. `POST /orders`;
3. the Snap `redirect_url` in a Custom Tab;
4. `POST /orders/{id}/refresh-status` on every return.

The write guard allows only those payment writes (ADR 0017, TT-029 amendment).
