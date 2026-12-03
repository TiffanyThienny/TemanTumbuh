# TT-028: Full test run of backend, web and Android (current working tree)

- **Status:** IN_PROGRESS
- **Assigned:** main session / `tt-qa-runner`
- **Created:** 2026-11-30

## Objective
Run every available automated check on the current working tree and record the actual results: backend vet and tests, web lint, typecheck and tests, Android unit tests and debug build. Measurement only: nothing is fixed.

## Scope
In: the commands under Test requirements, a QA report, and the main session's spot-check and no-change check.
Out:
- fixes of any kind;
- installs or downloads;
- the E2E smoke test and instrumented Android tests;
- `npm run build` (needs a Google Fonts download, TT-002 P-03);
- Android `lintDebug` (androidTest deps not cached, TT-002 P-02);
- starting, stopping or touching running services: the APIs on 8080/8081 and PostgreSQL on 5432 stay untouched;
- seeds and migrations against any non-test database;
- Git commands that change state.

## Rules
- Application code and config are read-only, including the uncommitted TT-027 Android changes (TT-027 is IN_REVIEW).
- No installs or downloads. Use Go 1.26.10 from the module cache (the Go on PATH is 1.25.7; `backend/go.mod` needs 1.26.0). Set `GOPROXY=off`, `GOTOOLCHAIN=local`, `GOFLAGS=-mod=readonly`, `TT_TEST_PG_CACHE=.tools\pgcache`. Run Gradle with `--offline`.
- Allowed side effects are generated, git-ignored output only:
  - Go build cache;
  - the test harness's embedded PostgreSQL on port 55432 and OS temp dirs;
  - `web/.next/`, `web/tsconfig.tsbuildinfo`, `web/next-env.d.ts`;
  - `android/build/`, `android/app/build/`, `android/.gradle/`, `android/.kotlin/`.
- A timeout is NOT VERIFIED, not a pass. Status values: PASS, FAIL, BLOCKED, NOT AVAILABLE, NOT VERIFIED.

## Files allowed to modify
- Main session: this task file and the TT-028 board row.
- `tt-qa-runner`: `docs/qa/2026-11-30-TT-028-full-test-run.md` (new).

## Files NOT allowed to modify
Everything in `backend/`, `web/`, `android/`, `e2e/`, `.claude/`, `.kiro/`, and all other docs and task files.

## Dependencies
Builds on `docs/qa/2026-11-14-TT-002-baseline-testing.md`. The working tree has 59 uncommitted changes at the start (mostly TT-027 Android work). Results describe that tree, not commit `3d77f9d`.

## Acceptance criteria
- [ ] Backend, web and Android are checked, or their limits are documented.
- [ ] Every command, its exit code, duration and pass/fail/skip counts are in the report.
- [ ] The main session spot-checked at least one result per module against raw output.
- [ ] A before/after content snapshot of `backend/`, `web/`, `android/` and `e2e/` (428 tracked and untracked files, SHA-256) shows no file changed.

## Test requirements
| Module | Commands |
|---|---|
| Backend (`backend/`) | `go version`, `go vet ./...`, `go test ./... -count=1 -cover` |
| Web (`web/`) | `npm run lint`, `npm run typecheck`, `npm test` |
| Android (`android/`) | `.\gradlew.bat testDebugUnitTest --offline --console=plain`, `.\gradlew.bat assembleDebug --offline --console=plain` |

## Review required
No (measurement only).

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-30 | main session | Created after the human asked to run all tests; before-snapshot taken (428 files); set IN_PROGRESS |
