# ADR 0018: Child profiles need an active subscription

> **Amended 2026-12-02 (TT-033, human decision).** These two decisions supersede "Limit" and "After the subscription ends" below:
> - **No free profile.** Creating **any** child profile requires an `ACTIVE` subscription. Otherwise the backend refuses with `402 CHILD_LIMIT_REACHED`, details `{"limit":0,"requires":"SUBSCRIPTION"}`.
> - **No locking.** When a subscription ends, every existing profile stays fully usable: readable, editable, deletable and usable for sessions. Only adding new profiles is blocked. `locked` stays in the API for compatibility and is always `false`, so `CHILD_LOCKED` is no longer returned.
>
> Basic learning stays available without a subscription and without choosing a child. The race-safe check (user row `FOR UPDATE`) is kept. The original text below is history.

Status: accepted (2026-12-01, human approval in TT-030: "Aturan + backend TT-007" and "Disimpan, dikunci"). It extends [ADR 0007](0007-child-learning-profile.md) and [ADR 0010](0010-monthly-subscription-only.md) and implements the child-profile part of the TT-007 target state.

## Context
- ADR 0007 allows child learning profiles owned by one Parent, but no limit on how many a Parent may create was decided.
- The human wants this model:
  - one child profile is free;
  - a second or further profile needs Premium.
- "Premium" is not a new product. It is the existing monthly subscription (ADR 0010), the only active plan in the data ("Bulanan", price and duration from `subscription_plans`, never from the client).
- Before this task, child profiles existed only on the Android device (ADR 0017 demo layer). A limit enforced only in the UI would be easy to bypass.

## Decision
- **Limit.** A Parent may own one child profile without a subscription. Creating a second or further profile requires an `ACTIVE` subscription at the time of the request. Otherwise the backend refuses with `402 CHILD_LIMIT_REACHED`, and the app shows the Premium offer. The check is enforced by the backend in the same transaction as the insert, with the Parent's user row locked `FOR UPDATE`, so two parallel requests cannot both pass the limit.
- **Premium = the active subscription.** No new plan, price or benefit is invented. Buying Premium is a normal `SUBSCRIPTION` order paid through Midtrans (ADR 0003). The profile limit opens only after the backend has verified the payment and the subscription is `ACTIVE`. A failed, cancelled, expired or denied payment never opens it.
- **After the subscription ends.** Profiles are never deleted because a subscription ends:
  - the oldest profile (by creation time, then id) stays usable;
  - the other profiles are kept but **locked**: readable and deletable, but not editable, not usable for new learning sessions, and shown with a renew prompt;
  - no new profile can be added beyond the first;
  - renewing unlocks them.

  "Locked" is computed by the backend on every read from the current subscription state. It is never stored and never trusted from the client.
- **Learning sessions (ADR 0007, O8).** A session may carry an optional `child_id`. The backend accepts it only when the child belongs to the authenticated Parent and is not locked.
- **Unchanged.** Exactly three roles; a child has no account. Fields, age rules and privacy rules come from ADR 0007. Learning content stays free and is never gated by this rule; only extra profiles are.

## Consequences
- New migration `0002_child_profiles` and new endpoints under `/me/children` (exact contract in `docs/api/api.md`). The migration number 0002 was previously planned for TT-019 CP1. That work takes the next free number.
- **Schema state.** The migration is applied to the demo database (`temantumbuh_demo`) only after the human's go-ahead.
  - The primary database is not migrated in TT-030.
  - Because the API refuses to start on an incompletely migrated schema, the primary API (8080) cannot be restarted with the new code until the primary database is migrated. That migration needs separate approval.
- The Android demo-mode local child store (ADR 0017) stays only for demo mode. The non-demo build uses the API.
- Account deletion (ADR 0007, Q6) is still not implemented. Deleting a profile deletes or anonymises its linked learning sessions (Q3).
