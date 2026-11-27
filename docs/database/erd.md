# TemanTumbuh ERD (PostgreSQL)

Owner: temantumbuh-database. Source of truth: `backend/migrations/0001_init.up.sql`. There is no child entity by design: learning activity belongs to the Parent account.

> **Superseded by [ADR 0007](../adr/0007-child-learning-profile.md)** (the "no child entity" clause above). **Target state (ADR 0007); implementation pending in TT-007.** A child learning profile owned by exactly one Parent account (no login, credentials or role). The schema will be defined in TT-007 through a new migration; migration 0001 stays unchanged. Today the schema below has no child table.

The approved target data is summarised below. **Target state; implementation pending; none of these tables or columns exist yet.**

- Child profile ([ADR 0007](../adr/0007-child-learning-profile.md)):
  - PostgreSQL, owned by one Parent;
  - holds a nickname, the birth year only and learning needs; no photo and no full birth date;
  - creation is allowed for estimated ages 0–7 and refused at 8 or older; existing profiles at 8 or older are kept with a notice (Q1);
  - stores no age-group link; all matching groups are computed from the estimated age (Q2);
  - Parent suspended: kept but not reachable;
  - Parent account deleted (Q6): profiles deleted, the `users` row anonymised and unusable for login rather than hard-deleted, and orders, payments, entitlements, subscriptions, refunds, commissions and audit logs kept. Today `orders.parent_id` references `users` without cascade.
- Age groups ([ADR 0011](../adr/0011-age-groups-and-material-guidance.md)):
  - `age_groups` table, admin-managed. `min_age` and `max_age` are whole years within 0–7, with `min_age ≤ max_age`, and overlaps are allowed (G1). The initial seed is only 3–4, 4–5 and 5–6;
  - `materials` ↔ `age_groups` many-to-many through `material_age_groups`;
  - no initial group covers estimated ages 0–2 or 7, and none is created automatically. Such a child may have no age-group-specific materials until an Admin configures a group, and the app may say so.
- New material data ([ADR 0011](../adr/0011-age-groups-and-material-guidance.md)): `learning_objectives`, `parent_instructions`, `learning_focus`, and a `material_activities` table.
- New learning-content data ([ADR 0011](../adr/0011-age-groups-and-material-guidance.md)): `learning_contents.teaching_instructions` and `activity_suggestion`.

Exact columns and constraints are defined in the implementation tasks (TT-007, TT-008).
>
> Other target-state changes, none implemented yet: the annual subscription plan is to be disabled, not deleted ([ADR 0010](../adr/0010-monthly-subscription-only.md), TT-006); the `GESTURE` simulation label kind is deprecated ([ADR 0008](../adr/0008-object-detection-only-ai.md), TT-006).

```mermaid
erDiagram
  users ||--o| teacher_profiles : "TEACHER has"
  users ||--o{ teacher_verifications : submits
  users ||--o{ refresh_tokens : has
  users ||--o{ materials : "TEACHER owns"
  categories ||--o{ materials : classifies
  categories ||--o{ learning_contents : groups
  learning_contents ||--o{ simulation_labels : "maps label to"
  materials ||--o{ material_files : has
  materials ||--o{ moderation_records : history
  users ||--o{ consultation_services : "TEACHER offers"
  users ||--o{ teacher_availability : "TEACHER sets"
  consultation_services ||--o{ consultation_bookings : booked
  users ||--o{ consultation_bookings : "PARENT books"
  consultation_bookings ||--o| reviews : "reviewed once"
  users ||--o{ orders : "PARENT places"
  orders ||--|{ order_items : contains
  orders ||--|| payments : "paid by"
  payments ||--o{ payment_events : logs
  order_items }o--o| materials : "MATERIAL item"
  order_items }o--o| subscription_plans : "SUBSCRIPTION item"
  order_items }o--o| consultation_bookings : "CONSULTATION item"
  orders ||--o| entitlements : grants
  orders ||--o| subscriptions : activates
  orders ||--o| commissions : "earns teacher"
  orders ||--o{ refunds : "may refund"
  payouts ||--o{ commissions : bundles
  users ||--o{ notifications : receives
  notifications ||--o{ notification_outbox : "delivery per channel"
  users ||--o{ notification_preferences : sets
  users ||--o{ device_tokens : registers
  users ||--o{ user_reports : files
  users ||--o{ administrative_audit_logs : "ADMIN acts"
```

## Key constraints (integrity is enforced by the database, not only by code)

| Rule | Constraint |
|---|---|
| Unique email (case-insensitive) | `users_email_lower_uq` on `lower(email)` |
| Exactly three roles | `users.role CHECK IN ('PARENT','TEACHER','ADMIN')` (see ADR 0002) |
| Verified teacher has approver + time | `teacher_profiles` CHECK |
| No double booking | `consultation_bookings` EXCLUDE USING gist `(teacher_id =, tstzrange(start_at,end_at) &&)` for active statuses (btree_gist) |
| One entitlement per parent+material | `entitlements UNIQUE (parent_id, material_id)` |
| One subscription per paid order | `subscriptions.order_id UNIQUE` |
| One commission per order | `commissions.order_id UNIQUE`, `commission_amount + net_amount = gross_amount` |
| One payment per order | `payments.order_id UNIQUE` |
| Webhook idempotency | `payment_events.dedupe_key UNIQUE` |
| One open/completed refund per order | partial unique index `refunds_open_uq` |
| One order item points to exactly one product | `CHECK (num_nonnulls(material_id, plan_id, booking_id) = 1)` |
| Duplicate notification prevention | `notifications UNIQUE (user_id, dedupe_key)`; `notification_outbox UNIQUE (notification_id, channel)` |
| Prices and amounts are positive integer IDR | CHECKs on `materials.price`, `orders.total_amount`, `payments.gross_amount`, etc. |
| Device token belongs to one user | `device_tokens.token UNIQUE` |
| Plan duration in range | `subscription_plans.duration_days` CHECK 1–730. **Target state (ADR 0010); implementation pending in TT-006.** Monthly plans only; the annual plan is disabled, not deleted, and its orders, payments and subscriptions are kept |
| Simulation label kind | `simulation_labels.kind CHECK IN ('GESTURE','OBJECT')`. `GESTURE`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work |

## Main indexes

`materials_public_idx (status, category_id, created_at)`, `materials_teacher_idx`, `orders_parent_idx`, `orders_status_idx`, `bookings_teacher_idx`, `bookings_hold_idx` (partial, pending holds), `notifications_user_idx`, `notifications_unread_idx` (partial), `notification_outbox_due_idx` (partial, pending), `commissions_teacher_idx`, `subscriptions_parent_idx`, `audit_logs_created_idx`.

## Status machines

- Material: `DRAFT → PENDING → APPROVED | REJECTED`; `PENDING → DRAFT` (withdraw); `APPROVED → UNPUBLISHED` (teacher or admin); `UNPUBLISHED → APPROVED` (admin republish only if the last record is an admin unpublish with no teacher edit since); `REJECTED/UNPUBLISHED → PENDING` (resubmit).
- Order/payment: see `docs/architecture/architecture.md` §6 and `internal/payment.CanTransition`.
- Booking: `PENDING_PAYMENT → WAITING_CONFIRMATION → CONFIRMED → COMPLETED | NO_SHOW`; `PENDING_PAYMENT → EXPIRED | CANCELLED`; `WAITING_CONFIRMATION → REJECTED | CANCELLED`; `CONFIRMED → CANCELLED`.
- Commission: `PENDING` (consultation, until delivered) → `EARNED` → `PAID_OUT` (simulated payout); any → `VOID` on refund/cancellation.

## Migrations and seeds

- Migrations are embedded in the binaries and applied only by `go run ./cmd/seed migrate` after its safety gate (ledger `public.schema_migrations`); the API never migrates and refuses a database that is not fully migrated or not UTF8 ([ADR 0015](../adr/0015-migration-and-seed-safety-gate.md)). Each `NNNN_name.up.sql` has a `down.sql`. Never edit an applied migration; add a new one.
- Seeds (every subcommand needs `APP_ENV` development/test, `-expect-db` and `-expect-port`; passwords only via `SEED_PASSWORD`; commands in `docs/setup/local-development.md`): `seed reference` (categories, numbers 0–10, letters A–Z, vocabulary, objects, simulation labels, plans), `seed admin` (development Admin; never changes an existing account, reset needs `-admin-id` and `-confirm-reset-admin`), `seed demo` (only on `temantumbuh_demo`: verified demo teacher, service, availability, demo parent). `seed demo-data` (only on `temantumbuh_demo` and MongoDB `temantumbuh_demo`: idempotent, marked demo data set for every page; see `demo-data.md`). Seeds contain no real personal data.
- Reference seed deprecations: the reference seed no longer creates the `Tahunan` (365-day) plan (TT-016); databases that already contain it keep it until TT-006 disables it ([ADR 0010](../adr/0010-monthly-subscription-only.md): disabled, not deleted). The `GESTURE` simulation labels (finger counts 0–5) are still seeded for compatibility until TT-006 defines the gesture removal stage ([ADR 0008](../adr/0008-object-detection-only-ai.md)).
