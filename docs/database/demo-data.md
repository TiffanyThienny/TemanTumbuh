# Demo data set (`seed demo-data`, TT-025)

Owner: `tt-backend`. Code: `backend/internal/seed/demodata*.go`, command in `backend/internal/seedcmd/seedcmd.go`, tests in `backend/internal/app/seed_demodata_test.go`. No schema change; it uses only existing tables and features.

## Where it writes

| Store | Target | Gate |
|---|---|---|
| PostgreSQL | `temantumbuh_demo` only | `-expect-db temantumbuh_demo`, `-expect-port`, the usual target checks (local server, UTF8, fully migrated), and `current_database()` checked again inside the transaction |
| MongoDB | database `temantumbuh_demo` only | `MONGO_URI` required, `MONGO_DB` must be exactly `temantumbuh_demo` |
| Files | `-storage-dir`, exactly the repository's `.tools/devstorage-demo` (e.g. `..\.tools\devstorage-demo` from `backend\`) | The repository root is the first folder above the working directory that holds `backend/go.mod` (module `github.com/temantumbuh/backend`) and `.tools`; no root found means refused. The path is made absolute and clean, symlinks are resolved on its deepest existing ancestor, and Windows comparisons ignore case; it must then equal the resolved `<repo>/.tools/devstorage-demo`. Refused (exit 3, nothing created): any other location, `..` escapes, nested `devstorage-demo` folders, a symlink or junction anywhere in `.tools`, `.tools/devstorage-demo` or its `public`/`private` areas, and anything equal to, inside or containing `.tools/devstorage-local`, `.tools/devstorage` or `STORAGE_DIR` (default `./storage`). Files go through the `platform.Storage` interface with exclusive create; a rollback deletes only the files that run wrote |

It also needs `APP_ENV=development`, `SEED_PASSWORD` (registration password rule) and an existing ACTIVE Admin (created with `seed admin`; the oldest ACTIVE Admin is the actor of every Admin action). Reference data (`seed reference`) must be present. Refusals exit 3 (missing inputs 2) and write nothing: no rows, no documents, no storage folder. `seed create-demo-db` creates only `temantumbuh_demo` (`TEMPLATE template0 ENCODING 'UTF8'`) on the expected local port, is a no-op when it exists as UTF8, and refuses another encoding or another name.

## Idempotency

- Every id is a UUIDv5 (`seed.DemoID`) of a fixed namespace and a stable key; every insert is `ON CONFLICT DO NOTHING`. Existing rows are never updated, so a second run changes nothing, including passwords.
- Ids and notification dedupe keys never contain the run date or a date computed from it, so a rerun on a later day also inserts nothing (tested with the run date moved by 9 days). The one difference from the app: the `BOOKING_CONFIRMED` dedupe key is `booking-confirmed:<booking id>`, without the slot start the app appends (`consultations.go`), because the seeder recomputes the start from the run date.
- `sales_count` is incremented only when the entitlement row is actually inserted, like `fulfilMaterial`.
- Availability is added only for a demo teacher who has none (a teacher's own edits are kept).
- Files are written only when the `material_files` row is missing, or when its file is gone (then the row gets the new key).
- MongoDB documents are inserted with `$setOnInsert` by `_id`, after the PostgreSQL transaction committed. If MongoDB fails, rerun: the PostgreSQL part is already complete.
- One PostgreSQL transaction with an advisory lock; any error rolls back and deletes the files that run wrote. The data is verified inside the transaction (`seed.VerifyDemoData`) before commit.
- Dates are relative to the run that first inserted a row; a later run does not move them (future bookings become past bookings over time).

## Markings

Emails `*@demo.temantumbuh.local`, names end with `(Demo)`, material titles start with `[DEMO]`, order codes `DEMO-...`, `payments.provider = 'DEMO_SEED'`, meeting URLs `https://example.invalid/demo-...`. No `payment_events` rows (their sources would claim Midtrans) and no `notification_outbox` rows (no push or email). Placeholder files: a one-page PDF that says DEMO and "not learning material", and a PNG cover with the word DEMO. Notification bodies that would name Midtrans say "riwayat demo, tanpa Midtrans" instead; types, categories and deep links are the ones the code uses, and so are the dedupe keys, except BOOKING_CONFIRMED (`booking-confirmed:<booking id>`, without the slot time, so a rerun on a later date adds nothing; TT-025 M-02).

## Content

- 4 parents (rich, subscriber, new without activity, SUSPENDED with reason), 4 teachers (3 VERIFIED by the Admin, 1 PENDING with a `teacher_verifications` row), 4 services, availability (Asia/Jakarta).
- 16 materials in the 4 reference marketplace categories: 11 APPROVED (3 featured, prices 8.000–35.000, some subscription-eligible, one subscription-only at price 0), 2 PENDING, 1 DRAFT, 1 REJECTED with reason, 1 UNPUBLISHED (bought earlier: the buyer keeps download access). MAIN files for every non-draft material, covers except for the rejected one, moderation records and audit entries for each status change.
- 20 orders: 10 material orders paid (one later REFUNDED: entitlement revoked, commission VOID, refund COMPLETED; one with a refund REQUESTED), 1 EXPIRED, 1 FAILED; 2 subscriptions (1 ACTIVE, 1 EXPIRED); 6 consultation bookings (2 COMPLETED with reviews, 1 CONFIRMED and 1 WAITING_CONFIRMATION in the future, 1 CANCELLED while unpaid, 1 REJECTED after payment with commission VOID and a refund REQUESTED).
- Commissions at `commission_rate_bps` (`gross * rate / 10000`): material EARNED at payment; consultation PENDING until COMPLETED (ADR 0005). Payouts: 1 PROCESSED_SIMULATED (its commissions PAID_OUT, amount = their net sum), 1 PENDING (amount = net sum of its EARNED commissions), as `adminCreatePayout`/`decidePayout` compute them.
- 2 user reports (OPEN, RESOLVED), the suspension, about 120 in-app notifications (older ones read).
- MongoDB: 12 `learning_sessions` over the last 14 days for the rich parent and the subscriber (NUMBER, LETTER, VOCABULARY, OBJECT; one still open) and about 90 `learning_events`; `attempted`/`completed` and `content_id` are `learning_contents` ids, OBJECT simulation events use `mode: "SIMULATED"`, no GESTURE data.

## Not covered

Child learning profiles and per-child progress (TT-007), trial/chapter/bundle offers (TT-018 Phase 2), real Midtrans payments and push delivery. `POST /admin/orders/{id}/reconcile` on a `DEMO-` order asks Midtrans and fails, because Midtrans never saw it. Audio/video materials have a PDF placeholder as MAIN file.
