# TemanTumbuh

An educational platform that helps parents of children aged 3–6 be their child's first teacher at home. Parents prepare and guide learning (numbers, letters, vocabulary, everyday objects), using a marketplace of teacher materials, a monthly subscription, and teacher consultations. Children take part in the activities but do not operate the phone.

| Part | Path | Stack | Users |
|---|---|---|---|
| Parent app | `android/` | Kotlin, Jetpack Compose, CameraX, Room, DataStore, TTS, FCM | Parent |
| Web dashboards | `web/` | Next.js 16, TypeScript, Tailwind v4 (BFF auth) | Teacher, Admin |
| API | `backend/` | Go, Gin, PostgreSQL, MongoDB, Redis, Midtrans, FCM | all |

Three roles: Parent, Teacher, Admin. The child is never an account or login. A child learning profile under the Parent account is the target design (ADR 0007), not implemented yet.

The only AI feature is Object Detection (ADR 0008). Today it is simulated and labelled "Simulasi AI · Mode Demo". The older gesture simulation is deprecated and still present in the code until it is phased out. A parent gate before the camera is planned (ADR 0009). It uses fingerprint (`BiometricPrompt`) when the device supports it, and an app PIN as the fallback. Subscriptions are monthly only (ADR 0010); the old annual plan is still in the code and data until it is disabled. Product rules and their current implementation status: `CLAUDE.md`.

## Quick start (local)

```powershell
# 1. Infrastructure without Docker (dev only, no MongoDB; the verified path for migrations and seeds):
#    in its own terminal, from backend/ (it keeps running):  go run ./cmd/devstack -data ..\.tools\devdata-<yourname>
#    Docker alternative: docker compose up -d. Seeds/migrations against the Compose database are NOT verified
#    (the local-server check may refuse it; Compose creates "temantumbuh"), see ADR 0015.

# 2. API: full, safe flow in docs/setup/local-development.md (ADR 0015)
cd backend
copy .env.example .env   # set JWT_SECRET; load the variables into your shell ($env:APP_ENV="development")
go run ./cmd/seed migrate -plan -expect-db temantumbuh_dev_utf8 -expect-port 5432
go run ./cmd/seed migrate -expect-db temantumbuh_dev_utf8 -expect-port 5432
go run ./cmd/seed reference -expect-db temantumbuh_dev_utf8 -expect-port 5432
powershell -File ..\docs\setup\scripts\seed-admin.ps1 -Database temantumbuh_dev_utf8 -Port 5432 -Email admin@temantumbuh.local
go run ./cmd/api         # never migrates; refuses a schema that is not fully migrated or not UTF8

# 3. Web
cd ../web
copy .env.example .env.local   # API_BASE_URL=http://localhost:8080
npm ci
npm run dev                    # http://localhost:3000

# 4. Android: see android/README.md (emulator uses http://10.0.2.2:8080)
```

Smoke test against a running stack: `powershell -File e2e/smoke.ps1 -Api http://127.0.0.1:8080 -Web http://localhost:3000`.

## Documentation

- Architecture: `docs/architecture/architecture.md`, decisions in `docs/adr/`
- API contract: `docs/api/api.md`
- Database: `docs/database/erd.md`, `data-placement.md`, `cache.md`
- Design system: `docs/design/`
- Midtrans Sandbox: `docs/setup/midtrans-sandbox.md`; Firebase: `android/README.md`
- Status: `docs/checklist.md`; tests: `docs/qa/test-report.md`; security review: `docs/reviews/`

## Development workflow

Development uses Claude Code only. Rules: `CLAUDE.md`. Ownership and subagents: `.collaboration/AGENT_MATRIX.md`. Workflow and task board: `.collaboration/HANDOFF_PROTOCOL.md`, `.collaboration/TASK_BOARD.md`. `.kiro/` is a legacy archive (see `.kiro/README.md`).
