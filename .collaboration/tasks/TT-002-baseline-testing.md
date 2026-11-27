# TT-002: Baseline health of backend, Android and web

- **Status:** IN_REVIEW
- **Assigned:** main session / `tt-qa-runner`
- **Created:** 2026-11-14

## Objective
Record the current build, test, lint and typecheck health of the backend (Go/Gin), the Android Parent app (Kotlin/Compose) and the web Teacher/Admin app (Next.js) before any code changes. This is a measurement task: nothing gets fixed.

## Scope
In: running the checks listed under Test requirements, a QA report, and spot-check verification by the main session.
Out: any fix, any change to application code or config, installs or downloads, instrumented Android tests, the E2E smoke test (needs a running stack), deployment, anything against production, TT-003.

## Rules
- Application code is read-only. Do not edit, create or delete any file in `backend/`, `android/`, `web/` or `e2e/`, including configs, dependencies, migrations, seeds and env files.
- Do not fix anything that turns up. Record it only.
- Do not change ADRs or other docs. The only exceptions are the new QA report and the TT-002 task file and board row.
- No deployment, nothing against production, and no commands that need real secrets or production connections.
- No installs or downloads: no `npm install`/`npm ci`, `go get`, `go mod tidy` or SDK installs. If a check needs a missing dependency, mark it BLOCKED and move on. Enforced with `GOPROXY=off`, `GOTOOLCHAIN=local` and Gradle `--offline`.
- Do not assume a module has tests. Check first.
- Allowed side effects are generated, git-ignored build output only:
  - `web/.next/`, `android/build/`, `android/app/build/`, `android/.gradle/`
  - `android/.kotlin/`, `web/tsconfig.tsbuildinfo` and a rewritten `web/next-env.d.ts` (all three approved by the human, 2026-11-14)
  - the Go build cache
  - the ephemeral local test PostgreSQL started by `backend/internal/app/harness_test.go`, with `TT_TEST_PG_CACHE` set to `.tools/pgcache`, never a real or shared database
- Use `go build ./...` (no output binary) or `go vet ./...`. Do not write binaries into the source tree.
- Before each command, read the script or config it uses and confirm it is safe under these rules. If a command could do anything beyond them, stop and ask.
- Long commands need a long enough timeout or a background run. A timeout is NOT VERIFIED, not a pass.
- Status values: PASS, FAIL, BLOCKED, NOT AVAILABLE, NOT VERIFIED. Never write "all modules pass" if any check is not PASS.

## Files allowed to modify
- Main session: `.collaboration/tasks/TT-002-baseline-testing.md`, the TT-002 row in `.collaboration/TASK_BOARD.md`.
- `tt-qa-runner`: `docs/qa/2026-11-14-TT-002-baseline-testing.md` (new). Name follows `.claude/agents/tt-qa-runner.md`; the human chose it over `docs/qa/TT-002-baseline-testing.md`.

## Files NOT allowed to modify
Everything in `backend/`, `android/`, `web/`, `e2e/` (generated output listed under Rules excepted), `docs/` apart from the new report, `.claude/`, `.kiro/`, other `.collaboration/` files.

## Dependencies
TT-001 DONE. Local toolchains as installed: Go, Node/npm with existing `web/node_modules`, `.tools/jdk17`, `.tools/android-sdk`, Gradle cache, `.tools/pgcache`.

## Expected output
`docs/qa/2026-11-14-TT-002-baseline-testing.md` containing:
1. Summary table (module × check → status).
2. Environment (OS, Go, Node/npm, JDK, Gradle, Android SDK, as detected).
3. Every command run.
4. Result of every test, build, lint and typecheck.
5. Errors and warnings with locations.
6. Modules or packages without tests.
7. Checks not run, and why.
8. Problems for later tasks (not fixed).

## Acceptance criteria
- [x] Backend checked, or its limits documented. Build, vet and tests PASS with the cached Go 1.26.10. With the Go on PATH (1.25.7) they FAIL (environment). Linters NOT AVAILABLE.
- [x] Android checked, or its limits documented. Unit tests and assembleDebug PASS. lintDebug BLOCKED (offline cache). Instrumented tests BLOCKED (runner and deps configured, no test sources, no emulator; corrected after human review).
- [x] Web checked, or its limits documented. Lint, typecheck and tests PASS. Build BLOCKED (`next/font/google` needs network).
- [x] Every command and its result is recorded in the report (17 commands, report §3).
- [x] The report exists at the agreed path: `docs/qa/2026-11-14-TT-002-baseline-testing.md`.
- [x] The main session verified the report (spot-check done; see Work log).
- [x] The snapshot comparison shows no application file changed (284/284 unchanged on path, size, mtime and SHA-256).

## Test requirements
For each command record: module, exact command, working directory, exit code, duration, pass/fail/skip counts, and the first relevant error or warning lines with file:line.

| Module | Checks (only if available) |
|---|---|
| Backend (`backend/`) | `go version` · `go build ./...` · `go vet ./...` · `go test ./... -count=1 -cover` · `golangci-lint` / `staticcheck` only if already installed · list packages with no `_test.go` files |
| Android (`android/`) | `gradlew.bat testDebugUnitTest --offline` · `assembleDebug --offline` · `lintDebug --offline` only if it runs without config changes · note missing SDK, emulator or dependencies. No instrumented tests |
| Web (`web/`) | `node -v`, `npm -v` · `npm run lint` · `npm run typecheck` · `npm test` · `npm run build` only if it needs no real secrets or env values (no `.env.local` exists; do not create one; BLOCKED if the build needs env) |

Verification by the main session: re-run at least one command per module or check claimed numbers against raw output, and compare a filesystem snapshot (path, size, mtime, SHA-256) of `backend/`, `web/`, `android/` and `e2e/` taken before any command with one taken afterwards. Excluded from the snapshot: `web/node_modules/`, `web/.next/`, `android/.gradle/`, `android/.kotlin/`, `android/build/`, `android/app/build/`, `web/tsconfig.tsbuildinfo`, `web/next-env.d.ts`. Before-snapshot: 284 files, taken 2026-11-14, kept in the session scratchpad.

## Review required
No, unless results show a possible security or contract problem (auth, payment, roles, entitlements, API shape). If so, `tt-reviewer` reports findings only.

## Known risks
- The embedded PostgreSQL library may want a different 16.x build than the cached `16.9.0` archive. It would then try to download, so the backend test is BLOCKED rather than run.
- Gradle `--offline` fails if any dependency is missing from the local cache; that is recorded as BLOCKED.
- No Git: the "no change" proof rests on the filesystem snapshot.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-14 | `tt-qa-runner` | Ran the backend, Android and web checks and wrote `docs/qa/2026-11-14-TT-002-baseline-testing.md`. It created no other repo file; raw logs went to the session scratchpad (`tt002-logs\`). Results: **Backend** go1.25.7 on PATH fails `go.mod requires go >= 1.26.0`; with the cached go1.26.10 toolchain (no download, `GOPROXY=off`, `GOTOOLCHAIN=local`), build, vet and test PASS (29/29 tests; coverage app 47.6, config 74.4, notify 5.8, payment 56.8, platform 38.5); golangci-lint/staticcheck NOT AVAILABLE. **Android** testDebugUnitTest PASS (61/61); assembleDebug PASS; lintDebug BLOCKED (androidTest deps not in offline cache); instrumented NOT AVAILABLE. **Web** lint, typecheck PASS; tests PASS (8 files, 72/72); build BLOCKED (`src/app/layout.tsx:2` `next/font/google` downloads fonts). E2E NOT AVAILABLE. Problems P-01 to P-08 listed, not fixed. Deviation it disclosed: it called the cached go1.26.10 binary directly because the Go on PATH is too old. | Report read in full: all 8 required sections present, no correction needed. **Spot-checks.** Backend: log shows 29 `--- PASS`, 0 FAIL/SKIP, and the per-package coverage matches; the source has 29 `func Test…`; I re-ran `go vet ./...` with go1.26.10 (exit 0, 54 s) and with the go on PATH (exit 1, same go.mod error). Match. Android: read the Gradle JUnit XML in `android/app/build/test-results/testDebugUnitTest/` directly: 10 suites, 61 tests, 0 failures/errors/skips, timestamp 2026-11-14T03:42Z; the logs show `BUILD SUCCESSFUL` for test and assemble, and `BUILD FAILED` with `No cached version of androidx.test.ext:junit:1.2.1` for lint. Match. Web: the log shows `Test Files 8 passed (8)` and `Tests 72 passed (72)`; `web/src` has 8 test files; I re-ran `npm run typecheck` (exit 0, 7 s). Match. **Snapshot.** The before-snapshot (284 files: path, size, mtime, SHA-256) was compared after the QA run and again after my reruns: 284 unchanged, 0 changed, 0 new, 0 deleted on all four fields. `web/tsconfig.tsbuildinfo` and `web/next-env.d.ts` (baseline recorded SHA-256 only) have the same SHA-256 and current mtimes from 2026-10-22/23, so neither was rewritten. **Review.** No security or contract finding, so `tt-reviewer` was not needed. |
| 2026-11-14 | `tt-qa-runner` (second run) | Report correction after human review, read-only: re-verify the status of Android instrumented tests and the E2E smoke test. Overwrote `docs/qa/2026-11-14-TT-002-baseline-testing.md` under a one-time exception approved by the human (its definition says "Never edit existing files"). No check was rerun. **E2E smoke: NOT AVAILABLE → BLOCKED** (`e2e/smoke.ps1` exists, 165 lines, needs a running API and web stack). This supersedes "E2E NOT AVAILABLE" in the entry above. **Android instrumented tests: NOT AVAILABLE kept, reason reworded**: runner and androidTest deps are declared (`android/app/build.gradle.kts:35,108-111`) but `android/app/src/androidTest/` does not exist, so there are zero instrumented tests; no emulator or system image either. The agent flagged this as a judgement call: read by Gradle task rather than by tests, it would be BLOCKED. Disclosed deviation: one string in its new section 11 (166 → 165 lines) was fixed with a PowerShell replace instead of a second full Write. | Diffed the corrected report against a copy taken before the correction: only lines 24, 30, 154, 155 and 208 changed, plus the new section 11; every PASS and FAIL result, number and command is identical. Evidence checked directly: `android/app/src` holds only `debug`, `main`, `test`; no `androidTest*` directory outside build output; `build.gradle.kts:35,108-111` as cited; `e2e/smoke.ps1` exists with 165 lines and its header requires a running stack; `.tools/android-sdk` has no `emulator` or `system-images`. `docs/qa/` has no new file. Snapshot rechecked: 284/284 identical on path, size, mtime, SHA-256; the two generated web files still match their baseline SHA-256. Not independently verified: that Gradle registers `connectedDebugAndroidTest` (Gradle was not run). |
| 2026-11-14 | `tt-qa-runner` (third run) | Second report correction, read-only, same one-time overwrite exception. The human explicitly approved **Android instrumented tests: NOT AVAILABLE → BLOCKED**. Changed the section 1 row, section 7 row, section 10 list item and section 11 (new "second correction" paragraph, table row, rewritten Android subsection). Reason recorded: runner and androidTest deps configured (`android/app/build.gradle.kts:35,108-111`); no `android/app/src/androidTest/` and no test cases; no emulator or system image; no Gradle task or test run for the correction. Single Write, no follow-up fix. This supersedes "instrumented NOT AVAILABLE" in the entries above. | Diffed against a copy taken before this correction: only lines 24, 154, 209 and section 11 changed; the E2E correction, the live-stack domain-checks row and every PASS/FAIL result, number and command are identical. Remaining NOT AVAILABLE statuses: Go linters and the live-stack domain-checks row only. `docs/qa/` still has 4 files. Snapshot rechecked: 284/284 identical on path, size, mtime, SHA-256; the two generated web files match their baseline SHA-256. Not re-verified by the agent or by me in this round: `libs.versions.toml:35,58-59` and `settings.gradle.kts:23` citations carried over from the first correction; `connectedDebugAndroidTest` registration (Gradle not run). |

## Open points for the human
- Resolved 2026-11-14: Android instrumented tests are BLOCKED (human decision).
- Final acceptance of TT-002 by the human is pending; the task stays IN_REVIEW until then.
- Report §7 row "Domain checks against a live stack (Mongo, Midtrans sandbox, FCM)" is NOT AVAILABLE with a BLOCKED-type reason (no credentials, no running stack). `tt-qa-runner` flagged it and did not change it.

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-14 | main session | Created; human chose report name `docs/qa/2026-11-14-TT-002-baseline-testing.md` and approved `android/.kotlin/`, `web/tsconfig.tsbuildinfo`, `web/next-env.d.ts` as generated side effects; before-snapshot taken (284 files); set IN_PROGRESS |
| 2026-11-14 | main session | QA report audited (complete); spot-checks matched for all three modules; snapshot 284/284 unchanged; all acceptance criteria met; set DONE. Module results stay as reported (not all PASS); follow-ups P-01 to P-08 are in the report, not started |
| 2026-11-14 | main session | Human review questioned two status classifications in the report (Android instrumented tests and E2E smoke: NOT AVAILABLE vs BLOCKED); set back to IN_REVIEW until `tt-qa-runner` verifies and corrects them |
| 2026-11-14 | main session | Human approved a one-time overwrite of the report by `tt-qa-runner`. Correction verified by diff: E2E smoke now BLOCKED; Android instrumented tests stay NOT AVAILABLE with a corrected reason. Stays IN_REVIEW: the instrumented-test classification and the live-stack domain-checks row await the human's decision |
| 2026-11-14 | main session | Human approved BLOCKED for Android instrumented tests; `tt-qa-runner` corrected the report (second overwrite under the same exception); diff and snapshot verified. Stays IN_REVIEW until the human accepts the final result |
