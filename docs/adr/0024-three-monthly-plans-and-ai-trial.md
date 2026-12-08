# ADR 0024: Three monthly plans (materials, AI, both) and a 3-day AI trial

Status: accepted (2026-12-08, human decision in TT-040). Extends ADR 0010 and ADR 0014; amends the demo write guard of ADR 0017.

## Context
Until now there was one monthly plan, which opened subscription materials. The human asked for three plans:
- materials only (every subscription material opens);
- AI only (all interactive features open, materials are still bought like everyone else);
- AI + materials (everything).

Decisions of the human (2026-12-08):
- names "Pustaka Ceria", "Main Ajaib" and "Tumbuh Lengkap";
- prices Rp49.000, Rp49.000 and Rp89.000 per 30 days;
- the AI package covers Tebak Benda with the camera, Benda Kesayanganku, Gerak & Joget and Menggambar Ajaib;
- a free 3-day trial;
- no new tables: extend the existing ones.

## Decision
- **Plan access.** `subscription_plans.access` is `MATERIALS`, `AI` or `ALL` (migration 0007, default `MATERIALS`, so existing plans keep their meaning). Admins set it on create and update.
  - Subscription materials open with an active `MATERIALS` or `ALL` plan (`hasMaterialsSubscription`). Download, the library and `access.via_subscription` all use this check.
  - The interactive features open with an active `AI` or `ALL` plan, or a running trial.
  - Extra child profiles (ADR 0018) still need any active subscription.
- **Trial.** `users.ai_trial_ends_at` holds the one trial per Parent account. `POST /me/ai-trial` sets it to now + 3 days only while it is NULL, and returns 409 `TRIAL_USED` afterwards, also after the trial ended. No order, no payment, no automatic charge.
- **Access answer.** `GET /me/access` returns `materials`, `ai`, `ai_source` (SUBSCRIPTION or TRIAL), `ai_trial_ends_at`, `ai_trial_available` and the active subscriptions. It is computed from PostgreSQL on every call and never cached (CLAUDE.md invariant: Redis is never the authority for entitlements).
- **Stacking.** A renewal stacks after the running period of a plan with the same access. A plan with another access starts now.
- **Enforcement.** The four features run on the device (ADR 0020–0023), so the Android app enforces the gate with the server's answer (`AiGate`). The app never decides access by itself, and a fresh entry always asks the server. A screen already open is not interrupted if a later re-check fails offline. This is a product gate, not a security boundary: the features hold no server data.
- **What stays free.** The in-app learning content (numbers, letters, vocabulary and object cards, ADR 0014) and the manual object simulation stay free and ungated.
- **Reference seed.** One active plan per access level with the prices above. The old default "Bulanan" (MATERIALS, 49 000, 30 days) is renamed "Pustaka Ceria"; other Admin plans are untouched.
- **Demo write guard (ADR 0017 amendment).** It also allows `POST me/ai-trial` (the backend decides the trial) and `POST notifications/{id}/read` and `notifications/read-all` (the user's own read state, so the unread badge can go down).

## Consequences
- Schema change: two nullable or defaulted columns, reversible (`0007_plan_access_and_ai_trial.down.sql`). Running databases need `seed migrate`, then `seed reference` for the three plans.
- API: `Plan.access`, `GET /me/access`, `POST /me/ai-trial` (`docs/api/api.md`). Older clients keep working: `access` is an added field.
- Web Admin: the plan form has a "Membuka" field and the table a "Membuka" column. Android: plan cards show what they open, the subscription screen shows what is open now, and the four features are behind `AiGate` with the trial button.
- Payment rules are unchanged: access only after a verified Midtrans payment (ADR 0003), prices only from the server.

## Amendment 2026-12-08 (TT-042): yearly plans and new prices
The human asked (2026-12-08) for a monthly **and** a yearly offer per plan, with prices that match the benefits, and for the monthly prices to go up. This re-enables yearly plans against ADR 0010 (which disabled the old annual plan), on the human's explicit request.
- Reference seed (`backend/internal/seed/seed.go`), one plan per access level and duration:

  | Access | Monthly (30 days) | Yearly (365 days) |
  |---|---|---|
  | `MATERIALS` | Pustaka Ceria, Rp59.000 | Pustaka Ceria Tahunan, Rp590.000 |
  | `AI` | Main Ajaib, Rp69.000 | Main Ajaib Tahunan, Rp690.000 |
  | `ALL` | Tumbuh Lengkap, Rp99.000 | Tumbuh Lengkap Tahunan, Rp990.000 |

  A yearly plan costs 10 monthly payments ("gratis 2 bulan"). The seed inserts a plan only when no active plan with the same access and `duration_days` exists; it never edits Admin plans.
- No schema change: `duration_days` already exists. Access, payment and stacking rules are unchanged; prices come only from the server.
- Android shows a Bulanan / Tahunan switch; a yearly card also shows the per-month equivalent and the saving (display only).
- The demo DB (`temantumbuh_demo`) was updated by hand for this request: monthly prices raised and the three yearly plans added.
