# ADR 0004: Consultation slot holds and late payments

Status: accepted (2026-10-22)

Decision:
- Slots are generated from teacher availability (Asia/Jakarta) minus active bookings; bookings must match a generated slot and start ≥ 2 h from now.
- A GiST exclusion constraint forbids overlapping `PENDING_PAYMENT`/`WAITING_CONFIRMATION`/`CONFIRMED` bookings per teacher.
- A new booking holds the slot for `booking_hold_minutes` (default 30). The Snap expiry equals the remaining hold. Expired holds are released by a worker and before each new booking.
- If payment succeeds after the hold lapsed: the booking is re-activated when the slot is still free (savepoint + constraint); otherwise it becomes `CANCELLED` with reason `SLOT_UNAVAILABLE`, a refund request is opened, and the parent and Admins are notified.
- Parents may cancel or reschedule ≥ 24 h before start; teachers may reject, cancel, or reschedule; every paid cancellation opens a refund request and voids the commission.
- Cancelling an unpaid booking also cancels its Midtrans checkout.

Consequences: no double booking even under concurrency (tested with 8 parallel requests). Parents are never charged without a defined outcome.
