# ADR 0005: NO_SHOW commissions are held for 72 hours

Status: accepted (2026-10-22, from security review F-08)

Context: a teacher alone can mark a parent as NO_SHOW, which would immediately earn the consultation fee.

Decision: COMPLETED earns the commission immediately. NO_SHOW keeps it `PENDING`, notifies Admins, and a worker moves it to `EARNED` after 72 hours unless the booking has an `OPEN` user report. Admins resolve disputes by refunding (which voids the commission) or dismissing the report.

Consequences: payouts for no-show sessions are delayed by three days; parents get a window to dispute.
