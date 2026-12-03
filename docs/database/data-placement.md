# Data placement: PostgreSQL vs MongoDB vs Redis

Owner: temantumbuh-database.

## Why two databases

PostgreSQL holds every business record whose correctness matters: accounts, permissions, money, access rights, schedules. These need foreign keys, unique and exclusion constraints, and multi-row transactions (a payment, its entitlement, the commission and the notification commit together or not at all).

MongoDB holds learning telemetry: a stream of small, schema-flexible events per session (item viewed, audio played, simulated gesture/object results; gesture is deprecated by [ADR 0008](../adr/0008-object-detection-only-ai.md)). This data is append-heavy, grows fastest, is never used for authorization or money, and its shape will change when real recognition models arrive (e.g. confidence vectors, frame metadata). A document store fits that better than adding nullable columns.

## Placement

| Data | Store | Notes |
|---|---|---|
| Users, roles, tokens, teacher profiles/verification | PostgreSQL | |
| Email verification state (`users.email_verified_at`, `email_verifications`) | PostgreSQL | TT-034. Only an HMAC of the code is stored. The resend cooldown (60 s) and the hourly send limit (5) are enforced in this table, never in Redis or in memory. Never cached. The code and the email body exist only in memory until the SMTP send |
| Learning content catalog (numbers, letters, vocabulary, objects), categories, simulation labels | PostgreSQL | Admin-managed reference data, cached in Redis |
| Materials, files metadata, moderation | PostgreSQL | File bytes in the storage abstraction |
| Orders, items, payments, payment events, entitlements, subscriptions, refunds, commissions, payouts | PostgreSQL | Never duplicated elsewhere |
| Services, availability, bookings, reviews | PostgreSQL | Exclusion constraint prevents overlap |
| Consultation chat sessions and messages (`consultation_sessions`, `consultation_messages`) | PostgreSQL | TT-031, ADR 0019. Business data of the booking; session state and expiry are decided in the request transaction. Never cached in Redis (private, changes every few seconds) and never copied to MongoDB |
| Notifications, outbox, preferences, device tokens | PostgreSQL | Written in the business transaction |
| Reports, audit logs, platform settings | PostgreSQL | |
| Child learning profiles (`child_profiles`) | PostgreSQL | Parent-owned; nickname, birth year, learning needs only. Never cached in Redis (private data) |
| `learning_sessions` | MongoDB | `{_id, parent_id, child_id?, category_codes[], attempted[], completed[], simulated_events, started_at, ended_at}`. `child_id` (TT-030) is a `child_profiles.id`, present only when the session is linked to a child |
| `learning_events` | MongoDB | `{_id, session_id, parent_id, child_id?, type, content_id, category_code, sim_kind, sim_label, mode:"SIMULATED", created_at}`, TTL 365 days. `sim_kind: "GESTURE"` and `category_code: "GESTURE"`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work. Existing gesture events age out through the 365-day TTL |
| Cached public reads | Redis | See `cache.md` |

Mongo documents store only PostgreSQL ids (`parent_id`, `child_id`, `content_id`). They never copy names, emails, prices, or payment/subscription/booking state. No images are stored anywhere: the camera preview is never uploaded, and simulation input is the label chosen by the parent.

## Revised concept (TT-005)

- **Implemented for profiles (TT-030, 2026-12-01; ADR 0007, ADR 0018).** `child_profiles` in PostgreSQL (migration 0002) and `child_id` on `learning_sessions` in MongoDB. Profiles are private Parent data and are never cached in Redis. Creating a profile requires an ACTIVE subscription, read from PostgreSQL in the insert transaction (ADR 0018 amendment, TT-033). Profiles are never locked: the API's `locked` flag is always `false` and nothing about it is stored. The session link is validated against the owning Parent when the session is created. Still not implemented: Parent account deletion (Q6). The original target text follows.

  A child learning profile owned by a Parent ([ADR 0007](../adr/0007-child-learning-profile.md)) is Parent-owned business data, stored in **PostgreSQL** (decision O14). Its fields are a nickname, the **birth year only** (R4; the age is an estimate computed as current year − birth year) and learning needs, with no photo and no full birth date (O7, R4). Ages (Q1, which partially supersedes O7 and R6):
  - a new profile is allowed for estimated ages 0–7 and refused at 8 or older;
  - an existing profile at 8 or older is kept with a notice.

  It stores no age-group link. All matching age groups are computed from the estimated age (R1, Q2, [ADR 0011](../adr/0011-age-groups-and-material-guidance.md)).

  When the Parent is suspended, profiles are kept but not reachable (R5). When the Parent account is deleted (Q6):
  - the Parent's profiles are deleted;
  - the account is anonymised and unusable for login;
  - transaction records in PostgreSQL that must be kept stay. Not implemented yet (no account-deletion flow).

  A learning session may optionally be linked to one child profile, validated against the owning Parent (O8). Implemented: `learning_sessions.child_id`. `learning_events.child_id` is copied from the event's session when that session is linked to a child (an id only), so the child's events can still be found after its sessions are gone.
- **ADR 0007, Q3. Implemented for child profile deletion (TT-030); pending for Parent account deletion.** When a child profile is deleted, the API first deletes the child's data in MongoDB, then the PostgreSQL row, while holding the row `FOR UPDATE` (session creation holds it `FOR SHARE`, so no new linked session can appear in between). The MongoDB steps, in order: (1) the child's `learning_events` (by `parent_id` and `child_id`, and by the child's session ids); (2) the child's `learning_sessions`; (3) the same events delete again, to catch events written meanwhile. Each MongoDB call made under the row lock is limited to 5 s.

  Partial failure: if MongoDB is unavailable, times out or fails at any step, the request returns 503 and the **profile row is kept**, but the MongoDB steps already completed stay done (for example, the events may already be deleted while the sessions remain). This is safe to retry: the remaining sessions and events are still found by `child_id`, and the profile row is deleted only after all three steps succeeded.

  Event race: `POST /learning/sessions/{id}/events` checks that the session exists and is open, copies its `child_id` onto the event, and after the insert checks the session again; if the session is gone, it deletes the event it just wrote and answers 404. So an event written during a child deletion is removed either by step 3 or by that check.

  Remaining gap: if MongoDB fails exactly at that compensating delete, the event stays (with its `child_id`) until the 365-day TTL. Running the child deletion again does not reach it, because the profile and its id are gone by then; there is no clean-up job for it today. When a Parent account is deleted (not implemented), documents that could still identify or be linked to that Parent must be deleted or irreversibly anonymised. Identifiable history is never kept as orphaned documents. Only genuinely anonymous aggregate statistics may be retained; none exist today, and no aggregation pipeline is designed here. The 365-day TTL on `learning_events` does not replace this deletion. Financial records in PostgreSQL are not affected (Q6).
- **Target state ([ADR 0011](../adr/0011-age-groups-and-material-guidance.md), R1); implementation pending (materials: TT-008; learning-content fields: a later task).** These are stored in **PostgreSQL** as admin and teacher business data:
  - age groups (`age_groups`; `min_age`/`max_age` whole years within 0–7 with `min_age ≤ max_age`, overlaps allowed, G1; initial seed only 3–4, 4–5 and 5–6 years);
  - the material ↔ age group link (`material_age_groups`, many-to-many);
  - material guidance fields (`learning_objectives`, `parent_instructions`, `material_activities`, `learning_focus`);
  - learning-content guidance (`teaching_instructions`, `activity_suggestion`).

  Public lists may be cached in Redis like other public reference data. No table or column exists yet.
- **Target state (ADR 0008); implementation pending in TT-009.** Object Detection is the only AI feature ([ADR 0008](../adr/0008-object-detection-only-ai.md)). How detection results are recorded in `learning_events` will be defined in TT-009. The rule above still holds: no camera images or frames are stored.

## Failure behaviour

- PostgreSQL down: API readiness fails (503); nothing is served from other stores as a substitute.
- MongoDB down/unconfigured: learning session endpoints return 503; simulation results still return (marked `event_recorded: false`). Learning content and commerce are unaffected.
- Redis down/unconfigured: every read goes to PostgreSQL; nothing fails and nothing is reported as cached.

## Indexes (MongoDB)

`learning_sessions {parent_id:1, started_at:-1}`, `{parent_id:1, child_id:1}` named `parent_child_partial`, partial on `child_id` existing (child deletion); `learning_events {session_id:1, created_at:1}`, `{parent_id:1, child_id:1}` named `parent_child_partial`, partial on `child_id` existing (child deletion), `{type:1, sim_kind:1, sim_label:1}` (admin aggregate stats), TTL `{created_at:1}` 365 days.

The two `parent_child_partial` indexes are created at API startup. If an index with that name or key pattern already exists with other options, startup logs a warning and keeps the existing index instead of failing. The demo MongoDB has never had these indexes, because this code was never deployed there.
