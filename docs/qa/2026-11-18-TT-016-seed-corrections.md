# QA report: TT-016 reference seed corrections

- Date: 2026-11-18
- Runner: tt-qa-runner
- Task: `.collaboration/tasks/TT-016-reference-seed-corrections.md`
- Module: backend
- Working directory (all commands): `c:\1.PROJECT\MobileApp\backend`
- Shell: Windows PowerShell 5.1

## Environment

Set for the command only, in each invocation:

```powershell
Remove-Item Env:DATABASE_URL, Env:MONGO_URI, Env:REDIS_URL -ErrorAction SilentlyContinue
$env:GOPROXY="off"
$env:TT_TEST_PG_CACHE="C:\1.PROJECT\MobileApp\.tools\pgcache"
```

Pre-check: `Get-NetTCPConnection -LocalPort 55432 -State Listen` returned nothing, so port 55432 was free before the test runs.

Isolation: none of the test output (full JSON log, targeted verbose log) contained a reference to `:5432`, `:5433`, `:6379` or `:27017`. The harness used its own embedded PostgreSQL (port 55432), miniredis and the in-memory learning store. No seed command, API process, or direct database connection was run by QA.

## Results per command

### 1. `go vet ./...`

- Exit code: 0
- Output: none (no findings)
- Result: PASS

### 2. `go test ./... -count=1`

- Exit code: 0
- Duration: `internal/app` 100.236 s
- Result: PASS

| Package | Result | Top-level tests pass / fail / skip |
|---|---|---|
| `internal/app` | ok | 20 / 0 / 0 |
| `internal/config` | ok | 1 / 0 / 0 |
| `internal/notify` | ok | 1 / 0 / 0 |
| `internal/payment` | ok | 5 / 0 / 0 |
| `internal/platform` | ok | 3 / 0 / 0 |
| `cmd/api`, `cmd/devstack`, `cmd/seed`, `internal/auth`, `internal/httpx`, `internal/learning`, `internal/seed`, `internal/simulation`, `migrations` | no test files | - |

The counts come from a second full run, `go test ./... -count=1 -json`, in the same environment (exit code 0). That run reported no subtest events, and none of its events had a fail or skip action.

### 3. Targeted verbose run

`go test ./internal/app -run 'TestReferenceSeedValues|TestLearningContentCacheAndRedisOutage|TestSimulationIsLabelledAndValidated|TestSubscriptionActivationAndExpiry' -count=1 -v`

- Exit code: 0
- Package: `ok github.com/temantumbuh/backend/internal/app 42.480s`
- Result: PASS (4 / 0 / 0)

```
--- PASS: TestSubscriptionActivationAndExpiry (1.90s)
--- PASS: TestLearningContentCacheAndRedisOutage (0.39s)
--- PASS: TestSimulationIsLabelledAndValidated (1.49s)
--- PASS: TestReferenceSeedValues (0.48s)
PASS
```

## Failures

None.

## Bugs

None found in this run.

## Not run and why

- Web, Android and E2E smoke tests are out of scope for this backend seed task, and no running stack was confirmed.
- `go run ./cmd/seed`, `go run ./cmd/api` and any check against the devstack PostgreSQL (5432), Windows PostgreSQL 18 (5433) or MongoDB (27017) were not run. They were prohibited for this task, and the seed corrections are covered only by the isolated test harness.
- QA did not read the seed source line by line to confirm the content values (letters, objects, "makan", sort order). That is covered only as far as `TestReferenceSeedValues` asserts it. Reviewing the assertions against the task tables is the `tt-reviewer`'s job.
- The emoji rendering risk on Android 8–9 was not checked, because no device or emulator was used.

## Overall result

PASS. `go vet ./...` and `go test ./... -count=1` both passed (exit code 0) on the isolated test PostgreSQL. The new `TestReferenceSeedValues` and the related existing tests passed.
