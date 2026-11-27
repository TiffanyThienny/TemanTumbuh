# Data placement: PostgreSQL vs MongoDB vs Redis

Owner: temantumbuh-database.

## Why two databases

PostgreSQL holds every business record whose correctness matters: accounts, permissions, money, access rights, schedules. These need foreign keys, unique and exclusion constraints, and multi-row transactions (a payment, its entitlement, the commission and the notification commit together or not at all).

MongoDB holds learning telemetry: a stream of small, schema-flexible events per session (item viewed, audio played, simulated gesture/object results; gesture is deprecated by [ADR 0008](../adr/0008-object-detection-only-ai.md)). This data is append-heavy, grows fastest, is never used for authorization or money, and its shape will change when real recognition models arrive (e.g. confidence vectors, frame metadata). A document store fits that better than adding nullable columns.

## Placement

| Data | Store | Notes |
|---|---|---|
| Users, roles, tokens, teacher profiles/verification | PostgreSQL | |
| Learning content catalog (numbers, letters, vocabulary, objects), categories, simulation labels | PostgreSQL | Admin-managed reference data, cached in Redis |
| Materials, files metadata, moderation | PostgreSQL | File bytes in the storage abstraction |
| Orders, items, payments, payment events, entitlements, subscriptions, refunds, commissions, payouts | PostgreSQL | Never duplicated elsewhere |
| Services, availability, bookings, reviews | PostgreSQL | Exclusion constraint prevents overlap |
| Notifications, outbox, preferences, device tokens | PostgreSQL | Written in the business transaction |
| Reports, audit logs, platform settings | PostgreSQL | |
| `learning_sessions` | MongoDB | `{_id, parent_id, category_codes[], attempted[], completed[], simulated_events, started_at, ended_at}` |
| `learning_events` | MongoDB | `{_id, session_id, parent_id, type, content_id, category_code, sim_kind, sim_label, mode:"SIMULATED", created_at}`, TTL 365 days. `sim_kind: "GESTURE"` and `category_code: "GESTURE"`: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work. Existing gesture events age out through the 365-day TTL |
| Cached public reads | Redis | See `cache.md` |

Mongo documents store only PostgreSQL ids (`parent_id`, `content_id`). They never copy names, emails, prices, or payment/subscription/booking state. No images are stored anywhere: the camera preview is never uploaded, and simulation input is the label chosen by the parent.

## Revised concept (TT-005)

- **Target state (ADR 0007); implementation pending in TT-007.** A child learning profile owned by a Parent ([ADR 0007](../adr/0007-child-learning-profile.md)) is Parent-owned business data, stored in **PostgreSQL** (decision O14). Its fields are a nickname, the **birth year only** (R4; the age is an estimate computed as current year − birth year) and learning needs, with no photo and no full birth date (O7, R4). Ages (Q1, which partially supersedes O7 and R6):
  - a new profile is allowed for estimated ages 0–7 and refused at 8 or older;
  - an existing profile at 8 or older is kept with a notice.

  It stores no age-group link. All matching age groups are computed from the estimated age (R1, Q2, [ADR 0011](../adr/0011-age-groups-and-material-guidance.md)).

  When the Parent is suspended, profiles are kept but not reachable (R5). When the Parent account is deleted (Q6):
  - the Parent's profiles are deleted;
  - the account is anonymised and unusable for login;
  - transaction records in PostgreSQL that must be kept stay. The schema is defined in TT-007. A learning session may optionally be linked to one child profile, validated against the owning Parent (O8). How that link is stored in the MongoDB collections will be defined in TT-007, so no field is documented here yet.
- **Target state (ADR 0007, Q3); implementation pending.** When a child profile or a Parent account is deleted, `learning_sessions` and `learning_events` documents that could still identify or be linked to that child or Parent are deleted or irreversibly anonymised. Today they hold `parent_id`; a child reference would come with TT-007. Identifiable history is never kept as orphaned documents. Only genuinely anonymous aggregate statistics may be retained; none exist today, and no aggregation pipeline is designed here. The 365-day TTL on `learning_events` does not replace this deletion. Financial records in PostgreSQL are not affected (Q6).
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

`learning_sessions {parent_id:1, started_at:-1}`; `learning_events {session_id:1, created_at:1}`, `{type:1, sim_kind:1, sim_label:1}` (admin aggregate stats), TTL `{created_at:1}` 365 days.
