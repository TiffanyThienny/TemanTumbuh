# TemanTumbuh backend (Go + Gin)

REST API under `/api/v1` with PostgreSQL (source of truth), MongoDB (learning telemetry), Redis (cache-aside), local file storage, Midtrans Sandbox payments, persistent notifications with an outbox and FCM push. Contract: `../docs/api/api.md`. Architecture: `../docs/architecture/architecture.md`.

## Layout

```
cmd/api        HTTP server + background workers (never migrates; refuses unless the schema is MANAGED and UTF8, ADR 0015)
cmd/seed       migrate | reference | admin | demo | create-demo-db | demo-data (the only way to apply migrations; safety gate in ADR 0015)
cmd/devstack   DEVELOPMENT ONLY: embedded PostgreSQL 16 + in-process Redis for machines without Docker
internal/app   handlers + services per module (users, teachers, catalog, materials, learning, commerce,
               finance, consultations, notifications, admin, workers)
internal/{auth,config,httpx,platform,payment,notify,simulation,learning,seed}
migrations     embedded SQL (0001_init.up/down.sql)
```

## Run locally

The full, safe flow (databases, backups, limitations) is in `../docs/setup/local-development.md`; the rules are in ADR 0015.

1. Infrastructure without Docker (the verified path for migrations and seeds):
   ```powershell
   go run ./cmd/devstack -data ..\.tools\devdata-<yourname>   # PostgreSQL 16 :5432 + Redis :6379 (no MongoDB); prepares temantumbuh_dev_utf8
   ```
   `docker compose up -d` (repo root) also starts PostgreSQL, MongoDB and Redis, but `seed` against the Compose database is **not verified**: its local-server check may refuse it, and Compose creates `temantumbuh`, not `temantumbuh_dev_utf8`.
2. Configuration: copy `.env.example` to `.env`, fill `JWT_SECRET` (≥ 32 chars in development, ≥ 48 elsewhere), and load the variables into your shell (`APP_ENV=development`, `DATABASE_URL` pointing at `temantumbuh_dev_utf8`).
3. Migrate and seed (every subcommand needs `APP_ENV` development/test, `-expect-db` and `-expect-port`; passwords only via `SEED_PASSWORD`, the `-password` flag is refused):
   ```powershell
   go run ./cmd/seed migrate -plan -expect-db temantumbuh_dev_utf8 -expect-port 5432   # read-only; exit 3 if it would refuse
   go run ./cmd/seed migrate -expect-db temantumbuh_dev_utf8 -expect-port 5432
   go run ./cmd/seed reference -expect-db temantumbuh_dev_utf8 -expect-port 5432
   powershell -File ..\docs\setup\scripts\seed-admin.ps1 -Database temantumbuh_dev_utf8 -Port 5432 -Email admin@temantumbuh.local
   ```
   Admins can only be created with `seed admin` (refused when `APP_ENV=production`). It never changes an existing account; a reset needs `-admin-id` and `-confirm-reset-admin` and ends all of that Admin's sessions, including a login or refresh running at the same moment (ADR 0015). `seed demo` writes only to `temantumbuh_demo` (`APP_ENV=development`).
   Demo environment (TT-025): `seed create-demo-db` creates only `temantumbuh_demo` (UTF8); `seed demo-data` fills it with marked demo data (PostgreSQL `temantumbuh_demo`, MongoDB database `temantumbuh_demo`, storage folder `-storage-dir`, exactly the repository's `.tools\devstorage-demo`, e.g. `..\.tools\devstorage-demo` from `backend\`). It is idempotent and fail-closed; see `../docs/database/demo-data.md`.
4. Start: `go run ./cmd/api` → `GET http://localhost:8080/api/v1/health/ready`. It never migrates and refuses a database that is not fully migrated or not UTF8.
5. Build a binary into a new folder (never over a running one): `$env:GOPROXY="off"; go build -trimpath -o ..\.tools\build\api-<timestamp>\api.exe ./cmd/api`, then record `Get-FileHash -Algorithm SHA256`. Details: `../docs/setup/local-development.md` ("Building the API").

Optional integrations, each reported honestly in `/health/ready` and `/admin/integrations`:
- Midtrans Sandbox: `MIDTRANS_SERVER_KEY`, `MIDTRANS_CLIENT_KEY` (see `../docs/setup/midtrans-sandbox.md`). Without them checkout returns 503 `PAYMENT_NOT_CONFIGURED`.
- FCM: `FCM_CREDENTIALS_FILE`. Without it push outbox rows are marked `SKIPPED` (in-app notifications still work).
- MongoDB: `MONGO_URI`. Without it learning-session endpoints return 503.
- Redis: `REDIS_URL`. Without it every read goes to PostgreSQL.

## Tests

```powershell
go vet ./...
go test ./... -count=1                     # downloads PostgreSQL 16 binaries on first run
$env:TT_TEST_PG_CACHE="<dir>"              # optional: reuse the downloaded binaries
go run golang.org/x/vuln/cmd/govulncheck@latest ./...
```

Integration tests start a real embedded PostgreSQL 16 and use miniredis, an in-memory learning store, and a test-only Midtrans mock / `httptest` server. Results: `../docs/qa/test-report.md`.

## Background workers

Notification outbox (5 s), booking-hold expiry (1 min), subscription expiry + 3-day reminders (5 min), payment reconciliation via Midtrans Status API (5 min), consultation reminders 24 h ahead (5 min), NO_SHOW commission release after 72 h (15 min). Disable with `WORKERS_ENABLED=false`.

## Security notes

bcrypt(12) passwords; JWT HS256 (15 min) + rotating refresh tokens with reuse detection; principal reloaded from PostgreSQL on every request; role and ownership checks on every route; MIME-sniffed uploads with random storage keys; sandbox CSP on streamed files; per-client and per-account rate limits; Midtrans signature + Status API verification; no secrets or tokens in logs. Review: `../docs/reviews/2026-10-22-security-review.md`.
