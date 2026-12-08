# TemanTumbuh ERD (PostgreSQL)

Owner: temantumbuh-database. Source of truth: the migrations in `backend/migrations/` (`0001_init.up.sql`, `0002_child_profiles.up.sql`, `0003_consultation_sessions.up.sql`, `0004_email_verification.up.sql`). The comment in 0001 that there is no child table is history: applied migrations are never edited, and 0002 adds `child_profiles` (ADR 0007, ADR 0018).

> **Implemented (TT-030, 2026-12-01): child learning profiles ([ADR 0007](../adr/0007-child-learning-profile.md), [ADR 0018](../adr/0018-premium-additional-child-profiles.md)).** Migration `0002_child_profiles` adds `child_profiles`, owned by exactly one Parent account (no login, credentials or role). Migration 0001 is unchanged. See "Child profiles" below. Parent account deletion (Q6) is still not implemented.

> **Implemented (TT-031, 2026-12-01): in-app consultation chat sessions ([ADR 0019](../adr/0019-in-app-only-consultation-sessions.md)).** Migration `0003_consultation_sessions` adds `consultation_sessions` and `consultation_messages`. Migrations 0001 and 0002 are unchanged. `consultation_bookings.meeting_url` is kept (no destructive change) but is no longer written or returned by the API. See "Consultation sessions" below.

> **Implemented (TT-034, 2026-12-02): email verification for Parent registration** (approved by the human). Migration `0004_email_verification` adds `users.email_verified_at` and `email_verifications`. Migrations 0001–0003 are unchanged. See "Email verification" below.

The approved target data is summarised below. **Target state; implementation pending; none of these tables or columns exist yet** (child profiles are the exception: implemented, see the next section).

- Child profile, remaining target ([ADR 0007](../adr/0007-child-learning-profile.md)):
  - Parent account deleted (Q6): profiles deleted, the `users` row anonymised and unusable for login rather than hard-deleted, and orders, payments, entitlements, subscriptions, refunds, commissions and audit logs kept. Not implemented; there is no account-deletion flow. Today `orders.parent_id` references `users` without cascade. (`child_profiles.parent_id` cascades, but the anonymisation flow must delete the profiles explicitly because the `users` row is kept.)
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
  users ||--o| email_verifications : "pending code (TT-034)"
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
  consultation_bookings ||--o{ consultation_sessions : "chat sessions"
  consultation_sessions ||--o{ consultation_messages : contains
  users ||--o{ consultation_messages : sends
  users ||--o{ orders : "PARENT places"
  users ||--o{ child_profiles : "PARENT owns"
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

## Child profiles (migration 0002, TT-030)

`child_profiles`:

| Column | Type | Constraint |
|---|---|---|
| `id` | uuid | PK, `gen_random_uuid()` |
| `parent_id` | uuid | NOT NULL, FK `users(id)` ON DELETE CASCADE |
| `nickname` | text | NOT NULL, `char_length(btrim(nickname))` 1–40 |
| `birth_year` | integer | NOT NULL, 2000–2200 (sanity bound; the 0–7 creation range is checked by the API against the current year) |
| `learning_needs` | text[] | NOT NULL DEFAULT `'{}'`, at most 10 items, no NULL items (item length 1–60 is checked by the API) |
| `created_at`, `updated_at` | timestamptz | NOT NULL DEFAULT `now()`; `updated_at` is set by the API on update |

Index `child_profiles_parent_created_idx (parent_id, created_at, id)`: the oldest-first list and the "oldest profile stays usable" rule.

- Only the birth year is stored; no photo, no date of birth, no age-group link (matching groups are computed from the estimated age, ADR 0011).
- `estimated_age`, `age_notice` and `locked` are computed by the API on every read and never stored. `locked` = no ACTIVE subscription and not the oldest profile (ADR 0018).
- The one-free-profile limit is enforced in the create transaction: the Parent's `users` row is locked `FOR UPDATE`, then the profiles are counted and the subscription is checked. It is not a database constraint because it depends on the subscription state.
- Learning sessions link to a profile by `child_id` in MongoDB only (see `data-placement.md`). There is no FK across stores; deleting a profile deletes its sessions and events in MongoDB first, then the row.

## Consultation sessions (migration 0003, TT-031)

`consultation_sessions`:

| Column | Type | Constraint |
|---|---|---|
| `id` | uuid | PK, `gen_random_uuid()` |
| `booking_id` | uuid | NOT NULL, FK `consultation_bookings(id)` (no cascade: bookings are never deleted) |
| `status` | text | NOT NULL DEFAULT `'ACTIVE'`, CHECK IN (`ACTIVE`, `ENDED`) |
| `started_by` | text | NOT NULL, CHECK IN (`PARENT`, `TEACHER`) |
| `started_at` | timestamptz | NOT NULL |
| `closes_at` | timestamptz | NOT NULL, the booking `end_at` when the session started; CHECK `closes_at >= started_at` |
| `ended_at` | timestamptz | NULL while ACTIVE; CHECK `ended_at >= started_at` |
| `end_reason` | text | NULL while ACTIVE; CHECK IN (`LEFT_APP`, `ENDED_BY_PARENT`, `ENDED_BY_TEACHER`, `HEARTBEAT_TIMEOUT`, `BOOKING_ENDED`) |
| `parent_joined_at`, `teacher_joined_at` | timestamptz | NULL until that role starts, joins or sends a heartbeat |
| `parent_last_seen_at`, `teacher_last_seen_at` | timestamptz | last heartbeat per role; CHECK: NULL exactly when the matching `*_joined_at` is NULL |
| `created_at`, `updated_at` | timestamptz | NOT NULL DEFAULT `now()` |

Table CHECKs: `(status = 'ACTIVE') = (ended_at IS NULL)` and `(status = 'ACTIVE') = (end_reason IS NULL)`, so an ENDED row cannot be set back to ACTIVE without clearing its end; the API never does that.

`consultation_messages`:

| Column | Type | Constraint |
|---|---|---|
| `id` | uuid | PK, `gen_random_uuid()` |
| `session_id` | uuid | NOT NULL, FK `consultation_sessions(id)` ON DELETE CASCADE |
| `seq` | bigint | `GENERATED ALWAYS AS IDENTITY`, UNIQUE (`consultation_messages_seq_key`); the polling cursor, monotonic for the whole database |
| `sender_id` | uuid | NOT NULL, FK `users(id)` (kept for audit, not returned by the API) |
| `sender_role` | text | NOT NULL, CHECK IN (`PARENT`, `TEACHER`) |
| `body` | text | NOT NULL, CHECK `char_length(body) <= 2000` and at least 1 character after trimming spaces, tabs and line breaks (the API stores the trimmed body) |
| `created_at` | timestamptz | NOT NULL DEFAULT `now()` |

Indexes: `consultation_sessions_one_active_idx` UNIQUE `(booking_id) WHERE status = 'ACTIVE'` (one ACTIVE session per booking); `consultation_sessions_booking_idx (booking_id, started_at DESC, id DESC)` (history); `consultation_messages_session_seq_idx (session_id, seq)` (polling after a cursor).

- Expiry is not a stored rule or a worker: every API request touching a session locks the session row `FOR UPDATE` in its transaction and ends it (`BOOKING_ENDED` or `HEARTBEAT_TIMEOUT`, 30 s) when due. Starts additionally lock the booking row `FOR UPDATE`, which serializes parallel starts; the partial unique index is the backstop.
- A message insert runs while its session row is locked, so within one session `seq` values become visible in order and an `after_seq` cursor never skips a message.
- Down migration: drops both tables (deletes all transcripts); `consultation_bookings` is untouched.

## Email verification (migration 0004, TT-034)

`users.email_verified_at timestamptz NULL DEFAULT now()`: NULL means the email address is not verified.

- The `ADD COLUMN ... DEFAULT now()` backfills every user that existed before 0004 (all existing accounts keep logging in).
- The default also keeps the seed commands (`admin`, `demo`, `demo-data`), which insert users directly and were not changed, producing verified accounts.
- The API registration paths always write the column explicitly: `register/parent` and `register/teacher` insert NULL. Only an unverified **PARENT** is refused at login (403 `EMAIL_NOT_VERIFIED`); Teachers are not verified by email in TT-034, so a newly registered Teacher keeps NULL and logs in normally.
- `POST /auth/verify-email` sets it to the verification time.
- The default is kept on purpose (TT-034 review L-3). Dropping it needs a follow-up first: the seed inserts that create Parents must write the column explicitly. Without that, `seed demo` (`internal/seed/seed.go`, demo Parent) and `seed demo-data` (`internal/seed/demodata.go`, users insert) would create unverified Parents that cannot log in. A new migration then drops the default.
- `register/parent` for an email held by an ACTIVE unverified Parent overwrites that row (review M-1) instead of inserting. This keeps the same `users.id`, bumps `token_version` and rotates the `email_verifications` row within the same send limits.

`email_verifications` (one pending code per user):

| Column | Type | Constraint |
|---|---|---|
| `user_id` | uuid | PK, FK `users(id)` ON DELETE CASCADE |
| `code_hash` | bytea | NOT NULL, CHECK `octet_length = 32`. HMAC-SHA256 of the 6-digit code, keyed from `JWT_SECRET` and bound to the user id; compared in constant time. The code itself is never stored or logged |
| `expires_at` | timestamptz | NOT NULL, 15 minutes after the send |
| `attempts` | integer | NOT NULL DEFAULT 0, CHECK 0–5: wrong codes for the current code; at 5 the code is dead (410 `CODE_EXPIRED`) |
| `last_sent_at` | timestamptz | NOT NULL; 60 s resend cooldown |
| `send_count_window_start` | timestamptz | NOT NULL; start of the current one-hour send window |
| `send_count` | integer | NOT NULL DEFAULT 1, CHECK 0–5: sends in the current window (at most 5 per hour) |
| `created_at`, `updated_at` | timestamptz | NOT NULL DEFAULT `now()` |

- Every write locks the `users` row `FOR UPDATE` first, then the `email_verifications` row (then `refresh_tokens` on a successful verification). This is the same order as login (R-01), password change, suspension and Admin reset.
- The row is deleted when the email is verified. A new code (resend) replaces the hash, resets `attempts` and the expiry, and counts one send.
- Email is sent after the commit. When the send fails, the API gives the send back (`last_sent_at` −60 s, `send_count` −1), so the user can request a new code at once.
- Down migration: drops the table and the column. Pending codes are lost, and accounts that were never verified can log in again.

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
| Plan access (ADR 0024, migration 0007) | `subscription_plans.access` CHECK `MATERIALS`/`AI`/`ALL`, default `MATERIALS`; `users.ai_trial_ends_at` (nullable) marks the one 3-day AI trial per Parent |
| Child profile belongs to one Parent; minimal fields | `child_profiles.parent_id` FK NOT NULL; nickname length, birth-year and `learning_needs` CHECKs |
| One ACTIVE chat session per booking; ended sessions stay ended | partial unique index `consultation_sessions_one_active_idx`; status/`ended_at`/`end_reason` CHECKs |
| One pending verification code per user; bounded attempts and sends | `email_verifications.user_id` PK; `attempts` CHECK 0–5; `send_count` CHECK 0–5; `code_hash` CHECK 32 bytes |
| Chat message length | `consultation_messages.body` CHECK (1–2000 characters after trimming) |
| Simulation label kind | `simulation_labels.kind CHECK IN ('GESTURE','OBJECT')`. `GESTURE`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work |

## Main indexes

`materials_public_idx (status, category_id, created_at)`, `materials_teacher_idx`, `orders_parent_idx`, `orders_status_idx`, `bookings_teacher_idx`, `bookings_hold_idx` (partial, pending holds), `notifications_user_idx`, `notifications_unread_idx` (partial), `notification_outbox_due_idx` (partial, pending), `commissions_teacher_idx`, `subscriptions_parent_idx`, `audit_logs_created_idx`, `child_profiles_parent_created_idx`, `consultation_sessions_one_active_idx` (partial, unique), `consultation_sessions_booking_idx`, `consultation_messages_session_seq_idx`.

## Status machines

- Material: `DRAFT → PENDING → APPROVED | REJECTED`; `PENDING → DRAFT` (withdraw); `APPROVED → UNPUBLISHED` (teacher or admin); `UNPUBLISHED → APPROVED` (admin republish only if the last record is an admin unpublish with no teacher edit since); `REJECTED/UNPUBLISHED → PENDING` (resubmit).
- Order/payment: see `docs/architecture/architecture.md` §6 and `internal/payment.CanTransition`.
- Booking: `PENDING_PAYMENT → WAITING_CONFIRMATION → CONFIRMED → COMPLETED | NO_SHOW`; `PENDING_PAYMENT → EXPIRED | CANCELLED`; `WAITING_CONFIRMATION → REJECTED | CANCELLED`; `CONFIRMED → CANCELLED`.
- Consultation session: `ACTIVE → ENDED` only (terminal). A new start after an end creates a new row.
- Commission: `PENDING` (consultation, until delivered) → `EARNED` → `PAID_OUT` (simulated payout); any → `VOID` on refund/cancellation.

## Migrations and seeds

- Migrations are embedded in the binaries and applied only by `go run ./cmd/seed migrate` after its safety gate (ledger `public.schema_migrations`); the API never migrates and refuses a database that is not fully migrated or not UTF8 ([ADR 0015](../adr/0015-migration-and-seed-safety-gate.md)). Each `NNNN_name.up.sql` has a `down.sql`. Never edit an applied migration; add a new one.
- Seeds (every subcommand needs `APP_ENV` development/test, `-expect-db` and `-expect-port`; passwords only via `SEED_PASSWORD`; commands in `docs/setup/local-development.md`): `seed reference` (categories, numbers 0–10, letters A–Z, vocabulary, objects, simulation labels, plans), `seed admin` (development Admin; never changes an existing account, reset needs `-admin-id` and `-confirm-reset-admin`), `seed demo` (only on `temantumbuh_demo`: verified demo teacher, service, availability, demo parent). `seed demo-data` (only on `temantumbuh_demo` and MongoDB `temantumbuh_demo`: idempotent, marked demo data set for every page; see `demo-data.md`). Seeds contain no real personal data.
- Reference seed deprecations: the reference seed no longer creates the `Tahunan` (365-day) plan (TT-016); databases that already contain it keep it until TT-006 disables it ([ADR 0010](../adr/0010-monthly-subscription-only.md): disabled, not deleted). The `GESTURE` simulation labels (finger counts 0–5) are still seeded for compatibility until TT-006 defines the gesture removal stage ([ADR 0008](../adr/0008-object-detection-only-ai.md)).
