# ADR 0010: Two purchase options: one-time material purchase and monthly subscription

Status: accepted (2026-11-16, human decisions D8 and D9 in TT-005; refined the same day by O4). ADR 0003 (Midtrans and the payment state machine) is **not** superseded. Every subscription purchase still goes through it unchanged. This ADR changes which plans may be sold.

**Extended by ADR 0014 (2026-11-20, TT-018).** The "one-time purchase" below now covers a single chapter (one Marketplace material) and bundles (collection, category, whole library), and a free trial is added. One-time ownership becomes one entitlement per Parent, material **and order**, so a material may have several sources. The monthly-only subscription rules in this ADR are unchanged.

Context: the revised concept has exactly two purchase options. One is a one-time purchase of a material, with a permanent entitlement. The other is a monthly subscription that unlocks subscription-eligible materials while it is active. Today:
- `subscription_plans.duration_days` allows 1–730 days (`backend/migrations/0001_init.up.sql:164`);
- the reference seed creates both "Bulanan" (30 days) and "Tahunan" (365 days) (`backend/internal/seed/seed.go:133-136`);
- renewal works by buying the plan again, and the new period starts after the current one ends (`backend/internal/app/commerce.go:573-595`);
- Midtrans is used only for one-off Snap payments.

Decision:
- **One-time purchase** stays as built. It is a permanent entitlement per Parent and material, granted only after a verified payment (ADR 0003).
- **Subscriptions are monthly only.** No other billing period is offered, and no annual plan is a purchase option.
- **Renewal is manual repurchase** of the monthly plan. There is no auto-renew, no stored payment method and no recurring charge. Subscription status, expiry and reminders stay visible to the parent.
- **The annual plan is disabled, not deleted.** It can no longer be bought. Its orders, payments, subscriptions and other transaction history are kept unchanged.

Reason: two clear options are easier for parents to understand. Manual renewal works today on the existing verified Snap flow. Recurring payments with Midtrans have not been verified for this account and would change the payment flow. Disabling instead of deleting keeps financial history intact; plans are also referenced by existing orders.

Consequences:
- **Target state; implementation pending in a later task (TT-006).**
  - The annual plan is still seeded and active in code and data.
  - The admin plan form and API still accept any duration.
  - The Android contract fixture `plans.json` still contains it.
- Current code behaviour, for reference:
  - Subscription access checks any active subscription until its end date, whatever its plan (`backend/internal/app/materials.go:99-103`), so disabling a plan does not end subscriptions already running.
- Existing annual subscribers (O4) keep their access until their current period ends. Disabling the annual plan only stops new purchases and renewals of it. This matches today's access check, so no access change is needed for them.
- Auto-renew would need verification of Midtrans recurring support and a new ADR.
