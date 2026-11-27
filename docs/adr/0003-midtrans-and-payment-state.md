# ADR 0003: Midtrans Snap with a monotonic payment state machine

Status: accepted (2026-10-22, amended after security review F-02)

Decision:
- `payment.Provider` interface; Midtrans implementation (Snap create, Core API status/cancel) over plain HTTPS. A mock exists only for tests.
- Prices come from PostgreSQL. Orders, items, payment rows are created in one transaction before calling Midtrans.
- Webhooks are verified by SHA-512 signature, then the state is fetched from the Get Status API. The payload itself is never applied because its signature does not cover `transaction_status`.
- `payment_events.dedupe_key` makes processing idempotent; `payment.CanTransition` makes it monotonic (PAID is only followed by REFUNDED; late success after expiry is accepted and re-validated).
- Fulfilment (entitlement, subscription, booking, commission, notifications) happens in the same transaction as the status change, guarded by unique constraints.
- Refunds are approved by Admins and executed in the Midtrans dashboard; local state changes only when Midtrans reports `refund`.
- Teacher payouts are simulated (`PROCESSED_SIMULATED`) and labelled as such.

Consequences: correctness does not depend on webhook ordering or client redirects. A Status API outage delays confirmation (Midtrans retries, reconciliation worker re-checks) instead of risking a forged state.
