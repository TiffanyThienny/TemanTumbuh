# QA report: TT-002 baseline health (backend, Android, web)

- **Task:** `.collaboration/tasks/TT-002-baseline-testing.md`
- **Runner:** `tt-qa-runner`
- **Date:** 2026-11-14
- **Type:** measurement only. Nothing was fixed or edited in `backend/`, `android/`, `web/` or `e2e/`.
- **Raw logs** (outside the repo, one file per command): `C:\Users\Thienny\AppData\Local\Temp\claude\ee6754f4c9e9f252\ab9d4a20-7214-4b15-b602-9fae239282b1\scratchpad\tt002-logs\` (full list in section 9).

## 1. Summary

| Module | Check | Status |
|---|---|---|
| Backend | `go version` (system Go) | PASS (go1.25.7, but too old for `go.mod`, see below) |
| Backend | `go build ./...` with system Go 1.25.7 + `GOTOOLCHAIN=local` | FAIL (environment: `go.mod requires go >= 1.26.0`) |
| Backend | `go build ./...` with the cached Go 1.26.10 toolchain | PASS |
| Backend | `go vet ./...` (Go 1.26.10) | PASS |
| Backend | embedded PostgreSQL version pre-check | PASS (`V16` = `16.9.0`, matches the cached archive) |
| Backend | `go test ./... -count=1 -cover` (Go 1.26.10) | PASS (29 tests: 29 passed, 0 failed, 0 skipped) |
| Backend | golangci-lint / staticcheck | NOT AVAILABLE |
| Android | JDK / Gradle / SDK detection | PASS (SDK found through `ANDROID_HOME`; `local.properties` `sdk.dir` invalid, see P-04) |
| Android | `gradlew.bat testDebugUnitTest --offline` | PASS (61 tests: 61 passed, 0 failed, 0 skipped) |
| Android | `gradlew.bat assembleDebug --offline` | PASS |
| Android | `gradlew.bat lintDebug --offline` | BLOCKED (androidTest dependencies are missing from the offline Gradle cache) |
| Android | Instrumented tests | BLOCKED (the instrumentation runner and androidTest dependencies are configured, `android/app/build.gradle.kts:35` and `:108-111`; no instrumented test source directory or test cases currently exist, `android/app/src/androidTest/` does not exist; no emulator or system image is available in `.tools\android-sdk`; out of scope anyway; see section 11) |
| Web | `node -v`, `npm -v` | PASS (v24.19.0, 11.17.0) |
| Web | `npm run lint` | PASS (0 problems) |
| Web | `npm run typecheck` | PASS (0 errors) |
| Web | `npm test` | PASS (8 files, 72 tests: 72 passed, 0 failed, 0 skipped) |
| Web | `npm run build` | BLOCKED (not run: `next/font/google` downloads fonts at build time, and downloads are prohibited) |
| E2E | `e2e/smoke.ps1` | BLOCKED (the script exists but needs a running API and web stack; no running stack; out of scope; see section 11) |

Not every check is PASS. The backend PASS results depend on the cached Go 1.26.10 toolchain, not the Go on PATH. Android lint and the web production build were not verified.

## 2. Environment (as detected)

| Item | Value |
|---|---|
| OS | Windows 11 Home Single Language, `Microsoft Windows NT 10.0.26200.0` |
| Go on PATH | `go version go1.25.7 windows/amd64` (`C:\Program Files\Go`); default env `GOTOOLCHAIN=auto`, `GOPROXY=https://proxy.golang.org,direct` |
| Go used for build/vet/test | `go version go1.26.10 windows/amd64`, already in the module cache at `C:\Users\Thienny\go\pkg\mod\golang.org\toolchain@v0.0.1-go1.26.10.windows-amd64\bin\go.exe` (matches `toolchain go1.26.10` in `backend/go.mod`). Nothing was downloaded. |
| Go env for every backend command | `GOPROXY=off`, `GOTOOLCHAIN=local`, `GOFLAGS=-mod=readonly`; `TT_TEST_PG_CACHE=c:\1.PROJECT\MobileApp\.tools\pgcache` for `go test` |
| embedded-postgres | `github.com/fergusstrange/embedded-postgres v1.34.0`; `config.go:158` `V16 = PostgresVersion("16.9.0")`; cache holds `embedded-postgres-binaries-windows-amd64-16.9.0.txz` |
| Node / npm | v24.19.0 / 11.17.0 (existing `web/node_modules`) |
| JDK | `openjdk version "17.0.20.1" 2026-08-18`, Temurin-17.0.20.1+1 (`.tools\jdk17`) |
| Gradle | 8.11.1 (wrapper distribution already cached), Kotlin DSL 2.0.20; AGP 8.7.3, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Room 2.6.1 |
| Android SDK (`.tools\android-sdk`) | `platforms/android-35`; `build-tools/34.0.0`, `35.0.0`; `platform-tools`; `cmdline-tools`. No `emulator`, no `system-images`. |
| Other | A pre-existing PostgreSQL service listens on port 5433 (running since 2026-11-12). It was not used or touched. The tests used their own embedded instance on 55432, which was stopped afterwards (port 55432 had no listener after the run). |

## 3. Commands run

Durations are wall-clock, measured with a stopwatch around each command.

| # | Module | Command | Working dir | Exit | Duration | Log |
|---|---|---|---|---|---|---|
| 1 | Backend | `go version` (PATH Go) | `backend` | 0 | 0.1 s | `backend-go-version.log` |
| 2 | Backend | `go build ./...` (PATH Go 1.25.7) | `backend` | 1 | 0.1 s | `backend-go-build-systemgo.log` |
| 3 | Backend | `<cached go1.26.10>\go.exe version` | `backend` | 0 | <1 s | `backend-go-version-cachedtoolchain.log` |
| 4 | Backend | `<cached go1.26.10>\go.exe build ./...` | `backend` | 0 | 63.3 s | `backend-go-build.log` |
| 5 | Backend | `<cached go1.26.10>\go.exe vet ./...` | `backend` | 0 | 26.3 s | `backend-go-vet.log` |
| 6 | Backend | `<cached go1.26.10>\go.exe list -f '{{.ImportPath}} test={{len .TestGoFiles}} xtest={{len .XTestGoFiles}}' ./...` | `backend` | 0 | <5 s | `backend-go-list-tests.log` |
| 7 | Backend | `<cached go1.26.10>\go.exe test ./... -count=1 -cover -v` | `backend` | 0 | 134.4 s | `backend-go-test.log` |
| 8 | Backend | `Get-Command golangci-lint, staticcheck` | repo | n/a | <1 s | `backend-linters-available.log` |
| 9 | Web | `node -v`; `npm -v` | `web` | 0 | <2 s | `web-node-npm-version.log` |
| 10 | Web | `npm run lint` (`eslint`) | `web` | 0 | 58.4 s | `web-lint.log` |
| 11 | Web | `npm run typecheck` (`tsc --noEmit`) | `web` | 0 | 9.3 s | `web-typecheck.log` |
| 12 | Web | `npm test` (`vitest run`) | `web` | 0 | 16.5 s | `web-test.log` |
| 13 | Android | `.tools\jdk17\bin\java -version` | `android` | 0 | <1 s | `android-java-version.log` |
| 14 | Android | `.\gradlew.bat --version --offline` | `android` | 0 | 26.3 s | `android-gradle-version.log` |
| 15 | Android | `.\gradlew.bat testDebugUnitTest --offline --console=plain` | `android` | 0 | 264.2 s | `android-testDebugUnitTest.log`, `android-testDebugUnitTest-junit-summary.log` |
| 16 | Android | `.\gradlew.bat assembleDebug --offline --console=plain` | `android` | 0 | 57.7 s | `android-assembleDebug.log` |
| 17 | Android | `.\gradlew.bat lintDebug --offline --console=plain` | `android` | 1 | 10.4 s | `android-lintDebug.log` |

All web commands ran with `NEXT_TELEMETRY_DISABLED=1` set for the process only. All Android commands ran with `JAVA_HOME=c:\1.PROJECT\MobileApp\.tools\jdk17` and `ANDROID_HOME=c:\1.PROJECT\MobileApp\.tools\android-sdk` set for the process only. `.tools\gw.ps1` was not used.

Deviations, stated openly:
- **Go toolchain.** The prompt asks for `GOTOOLCHAIN=local`. With the Go on PATH (1.25.7) that fails at once (command 2). I then called the Go 1.26.10 binary that was already in the module cache directly, still with `GOTOOLCHAIN=local` and `GOPROXY=off`, so no toolchain switch or download could happen. It is the exact toolchain `go.mod` pins.
- **`-v` added to `go test`.** I added it only to count individual tests. It does not change what runs.

Safety checks done before running:
- `backend/internal/app/harness_test.go:52-59`: embedded PG uses `TT_TEST_PG_CACHE` as its cache, `os.MkdirTemp` for the runtime and data, and port 55432. Other tests write only to `t.TempDir()` (`harness_test.go:125`, `platform_test.go:75`). No test reads `.env` or other env vars.
- `web/package.json` scripts: `eslint` (no `--fix`), `tsc --noEmit` (writes only `tsconfig.tsbuildinfo`, which is allowed), `vitest run`.
- `android/app/build.gradle.kts:67-69`: KSP exports the Room schema into `android/app/schemas/` (source tree). Room 2.6.1 rewrites that file only when the schema differs. I hashed `app/schemas/id.temantumbuh.app.data.local.AppDatabase/1.json` before and after every Gradle run. It stayed the same (SHA-256 `E6445D975347973C1C5811147626907052F7B4695AAB70499755BB00E04561B2`, mtime `2026-10-22T15:08:36`).

## 4. Results

### Backend
- **build (PATH Go 1.25.7):** FAIL. `go: go.mod requires go >= 1.26.0 (running go 1.25.7; GOTOOLCHAIN=local)`.
- **build (Go 1.26.10):** PASS, no output.
- **vet (Go 1.26.10):** PASS, no findings.
- **test:** PASS. 29 top-level tests passed, 0 failed, 0 skipped, and no subtests. This matches the 29 `func Test…(t *testing.T)` declarations found in the source.

| Package | Result | Tests | Coverage |
|---|---|---|---|
| `internal/app` | ok (102.3 s) | 19 | 47.6% |
| `internal/config` | ok (0.7 s) | 1 | 74.4% |
| `internal/notify` | ok (0.8 s) | 1 | 5.8% |
| `internal/payment` | ok (1.5 s) | 5 | 56.8% |
| `internal/platform` | ok (1.6 s) | 3 | 38.5% |
| `cmd/api`, `cmd/devstack`, `cmd/seed`, `internal/auth`, `internal/httpx`, `internal/learning`, `internal/seed`, `internal/simulation` | no test files | 0 | 0.0% |
| `migrations` | `[no test files]` | 0 | n/a |

The `internal/app` tests that passed include the domain checks: `TestRoleAuthorizationIsServerSide`, `TestBookingConcurrencyPreventsDoubleBooking`, `TestMaterialPurchaseWebhookIdempotentAndEntitlement`, `TestPaymentExpiredCancelledAndFailed`, `TestSubscriptionActivationAndExpiry`, `TestMaterialModerationWorkflowAndOwnership`, `TestSimulationIsLabelledAndValidated`, `TestWebhookNeverTrustsUnsignedPayloadFields` and `TestLearningContentCacheAndRedisOutage`. The log has no `panic`, `warn` or `error` lines.

### Android
- **testDebugUnitTest:** PASS. `BUILD SUCCESSFUL in 4m 23s`, 26 tasks executed. JUnit XML (timestamps 2026-11-14T03:42Z, from this run) shows 61 tests, 0 failures, 0 errors, 0 skipped:

| Class | Tests |
|---|---|
| `data.api.ApiContractTest` | 18 |
| `data.auth.TokenAuthenticatorTest` | 4 |
| `data.repository.LearningRepositoryTest` | 6 |
| `domain.learning.LearningItemMapperTest` | 6 |
| `domain.learning.LearningLanguageMappingTest` | 4 |
| `domain.navigation.DeepLinkParserTest` | 3 |
| `domain.payment.PaymentStatusMapperTest` | 4 |
| `domain.simulation.SimulatedRecognizersTest` | 7 |
| `domain.tts.TtsDecisionTest` | 5 |
| `ui.auth.LoginViewModelTest` | 4 |

- **assembleDebug:** PASS. `BUILD SUCCESSFUL in 57s`, 38 tasks (19 executed, 19 up-to-date). Output: `android/app/build/outputs/apk/debug/app-debug.apk` (14,954,809 bytes, 2026-11-14 10:43). The log has no Kotlin `w:`/`e:` lines.
- **lintDebug:** BLOCKED. `Execution failed for task ':app:generateDebugAndroidTestLintModel'` → `Could not resolve all files for configuration ':app:debugAndroidTestCompileClasspath'` → `No cached version of androidx.test.ext:junit:1.2.1 available for offline mode`, plus `androidx.test.espresso:espresso-core:3.6.1`, `androidx.compose.ui:ui-test-junit4:1.7.6`, `androidx.collection:collection:1.4.0`, `com.google.android.datatransport:transport-api:3.0.0`, `com.google.android.gms:play-services-basement:18.0.0`, and "6 more failures with identical causes". This is a missing-dependency problem in the offline cache, not a lint finding. Lint itself never ran.

### Web
- **lint:** PASS. `eslint` printed no problems.
- **typecheck:** PASS. `tsc --noEmit` printed no errors.
- **test:** PASS. `Test Files 8 passed (8)`, `Tests 72 passed (72)`, duration 13.38 s. Files: `components/notifications/notifications.test.tsx`, `components/ui/states.test.tsx`, `lib/api/client.test.ts`, `lib/auth/auth.test.ts`, `lib/bff/client-ip.test.ts`, `lib/bff/proxy-core.test.ts`, `lib/validation/validation.test.ts`, `lib/status-format.test.ts`. Vitest printed only a performance note: "jsdom was created 8 times · 48.79s total, 70% of tracked time".
- **build:** BLOCKED, not run. See section 7.

## 5. Errors and warnings with locations

| Where | Message | Kind |
|---|---|---|
| `backend/go.mod:3,5` (`go 1.26.0`, `toolchain go1.26.10`) vs Go on PATH 1.25.7 | `go.mod requires go >= 1.26.0 (running go 1.25.7; GOTOOLCHAIN=local)` | Environment |
| `android/local.properties` (`sdk.dir`) | `WARNING: ... Where: sdk.dir property in local.properties file. Problem: Directory does not exist` (every Gradle run; Gradle fell back to `ANDROID_HOME`) | Environment warning |
| `android/app/build.gradle.kts:108-111` (androidTest deps) | `lintDebug`: `No cached version of androidx.test.ext:junit:1.2.1 available for offline mode` and 11 more | Environment / offline cache |
| `web/src/app/layout.tsx:2` | `import { Inter, Nunito } from "next/font/google"`: fetched from Google Fonts during `next build`, so the build was not run | Build needs network |
| web vitest | jsdom environment setup takes 70% of test time (performance note, not a failure) | Info |

No compiler, vet, eslint or tsc warnings came from application code.

## 6. Modules and packages without tests

- **Backend packages with no `_test.go`:** `cmd/api`, `cmd/devstack`, `cmd/seed`, `internal/auth`, `internal/httpx`, `internal/learning`, `internal/seed`, `internal/simulation`, `migrations`. `internal/auth`, `internal/httpx` and `internal/simulation` are partly exercised through the `internal/app` HTTP integration tests, but they have no unit tests and their per-package coverage is 0.0% (`-cover` without `-coverpkg`). `internal/notify` has only 5.8% coverage.
- **Android (`app/src/main/java/id/temantumbuh/app/`)** has no unit tests in `data/local`, `data/prefs`, `data/push`, `domain/model`, `notifications`, or any `ui/*` except `ui/auth` (account, commerce, common, components, consultation, home, learning, marketplace, notifications, simulation, theme). There are no instrumented tests in `app/src/androidTest`. Their dependencies are declared but not cached.
- **Web (`web/src/`)** has no test files in `app/**` (pages, layouts, route handlers under `app/api/auth/*` and `app/api/proxy/[...path]`), `components/admin`, `components/shell`, `components/teacher`, `lib/hooks`, or `proxy.ts` (route protection). The proxy core logic is tested through `lib/bff/proxy-core.test.ts`.

## 7. Checks not run, and why

| Check | Status | Reason |
|---|---|---|
| `npm run build` (web) | BLOCKED | `web/src/app/layout.tsx:2` uses `next/font/google`, and `next build` downloads those fonts from Google. Downloads are prohibited for TT-002. As a secondary risk, no `API_BASE_URL` is set. `src/lib/env.ts:3-5` throws if it is read, though the handlers that read it are `force-dynamic`. No `.env.local` was created. |
| `lintDebug` (Android) | BLOCKED | It ran, but failed during dependency resolution offline (section 4). No lint results. |
| golangci-lint / staticcheck | NOT AVAILABLE | Neither is on PATH or in `%USERPROFILE%\go\bin`. |
| Android instrumented tests | BLOCKED | Out of scope. The instrumentation runner and androidTest dependencies are configured (`android/app/build.gradle.kts:35` and `:108-111`). No instrumented test source directory or test cases currently exist (`android/app/src/androidTest/` does not exist). No emulator or system image is available in `.tools\android-sdk`. In addition, androidTest deps are not cached. See section 11. |
| E2E smoke (`e2e/smoke.ps1`) | BLOCKED | The script exists but needs a running API and web stack with seeded data. No running stack. Out of scope. See section 11. |
| Domain checks against a live stack (Mongo persistence, real Midtrans sandbox, FCM delivery) | NOT AVAILABLE | No MongoDB, Midtrans or FCM credentials, and no running stack. Only the in-process tests in section 4 cover these areas (in-memory learning store, Midtrans mock or httptest). |

## 8. Problems for later tasks (not fixed)

No product-code test, build, vet, lint or typecheck failure was observed, so no `BUG-TT-002-NN` entries are filed. These environment and coverage problems remain:

| ID | Problem | Severity | Suggested owner |
|---|---|---|---|
| P-01 | Go on PATH is 1.25.7, but `backend/go.mod` needs ≥1.26.0 (toolchain 1.26.10). With `GOTOOLCHAIN=local` or offline, the documented `go vet ./...` / `go test ./...` fail unless the cached 1.26.10 toolchain is used. Document this in setup, or install Go 1.26.x. | Medium | main session (`docs/setup/`) |
| P-02 | Android `lintDebug` cannot run offline: androidTest dependencies (`androidx.test.ext:junit:1.2.1`, `espresso-core:3.6.1`, `ui-test-junit4:1.7.6`, …) are not in the Gradle cache. Needs one online dependency fetch, with human approval. | Medium | main session / `tt-android` |
| P-03 | Web production build is unverified because `next/font/google` needs network at build time. Either approve a network build, or self-host the fonts (`next/font/local`) so the build is reproducible offline. | Medium | `tt-web` (decision: main session) |
| P-04 | `android/local.properties` `sdk.dir` points to a directory that does not exist. Gradle warns on every run and only works because `ANDROID_HOME` is set. | Low | `tt-android` (machine-local file) |
| P-05 | Backend packages without unit tests: `internal/auth`, `internal/httpx`, `internal/simulation`, `internal/learning` (Mongo store), `internal/seed`; `internal/notify` has 5.8% coverage. | Low | `tt-backend` |
| P-06 | Android has no tests for most `ui/*` ViewModels (commerce, consultation, learning, marketplace, simulation), `data/local` (Room) or `notifications`, and no instrumented tests. | Low | `tt-android` |
| P-07 | Web has no tests for `src/proxy.ts`, the `app/api/auth/*` route handlers, or the teacher/admin components. | Low | `tt-web` |
| P-08 | Room schema export goes to `android/app/schemas/` (`app/build.gradle.kts:68`), inside the source tree. Every Gradle compile can write there if the entity schema changes. It did not change in this run (hash identical). Note this for future snapshot-based no-change checks. | Info | `tt-android` |

## 9. Raw log files

All files are in `C:\Users\Thienny\AppData\Local\Temp\claude\ee6754f4c9e9f252\ab9d4a20-7214-4b15-b602-9fae239282b1\scratchpad\tt002-logs\`:

- `backend-go-version.log`
- `backend-go-build-systemgo.log`
- `backend-go-version-cachedtoolchain.log`
- `backend-go-build.log`
- `backend-go-vet.log`
- `backend-go-list-tests.log`
- `backend-go-test.log`
- `backend-linters-available.log`
- `web-node-npm-version.log`
- `web-lint.log`
- `web-typecheck.log`
- `web-test.log`
- `android-java-version.log`
- `android-gradle-version.log`
- `android-testDebugUnitTest.log`
- `android-testDebugUnitTest-junit-summary.log`
- `android-assembleDebug.log`
- `android-lintDebug.log`

## 10. Overall result

**Baseline is mixed. Not every check is PASS.** Everything that ran on application code passed:
- backend build, vet and 29 tests with Go 1.26.10
- Android 61 unit tests and the debug APK
- web lint, typecheck and 72 tests

These are not verified:
- the backend with the Go on PATH (FAIL, environment)
- Android lint (BLOCKED)
- the web production build (BLOCKED)
- static Go linters (NOT AVAILABLE)
- the E2E smoke test (BLOCKED)
- Android instrumented tests (BLOCKED: the instrumentation runner and androidTest dependencies are configured, `android/app/build.gradle.kts:35` and `:108-111`; no instrumented test source directory or test cases currently exist; no emulator or system image is available in `.tools\android-sdk`)

## 11. Corrections (2026-11-14)

After the human's review of this report, two status classifications were re-verified by reading files only. This file was then overwritten under a one-time exception, approved by the human for TT-002 only, to the rule that `tt-qa-runner` never edits an existing file. No check from the original run was rerun, and no build, test, Gradle task or smoke script was run for this correction. All PASS and FAIL results, numbers, commands and durations above are unchanged.

Second correction (2026-11-14): the first correction had kept Android instrumented tests at NOT AVAILABLE and only reworded the reason. The human then explicitly approved changing that status to BLOCKED. This file was overwritten a second time under the same TT-002-only exception. The evidence was re-verified by reading files only (`android/app/build.gradle.kts`, a listing of `android/app/src` and a listing of `.tools\android-sdk`). No Gradle task or test was run for this correction, and no build or smoke script either. Only the Android instrumented tests entries (section 1 row, section 7 row, section 10 list) and this section changed. Everything else, including the E2E smoke correction below, is unchanged.

Definitions used: BLOCKED = the check exists in the project but could not run (missing dependency, env or device). NOT AVAILABLE = no such script, task or tool in the project.

| Item | Old status | New status | Lines changed |
|---|---|---|---|
| E2E smoke test (`e2e/smoke.ps1`) | NOT AVAILABLE | BLOCKED | Section 1 row, section 7 row, section 10 list |
| Android instrumented tests | NOT AVAILABLE | BLOCKED (second correction, approved by the human) | Section 1 row, section 7 row, section 10 list |

### E2E smoke test: NOT AVAILABLE → BLOCKED

- The script exists: `e2e/smoke.ps1` (165 lines, the only file in `e2e/`). It was read, not run.
- `e2e/smoke.ps1:1-2`: it is a live smoke test against a running API and Next.js BFF. `e2e/smoke.ps1:5-8`: defaults `http://127.0.0.1:8080` and `http://localhost:3000`.
- `e2e/smoke.ps1:3-4`: it needs `seed reference`, a seeded admin and seeded demo users. Midtrans Sandbox keys are optional (503 is accepted, `e2e/smoke.ps1:149`), and so is MongoDB (503 is accepted, `e2e/smoke.ps1:95`).
- `e2e/smoke.ps1:75-76`: the first check calls `GET /api/v1/health/ready`. `e2e/smoke.ps1:99`: the web checks log in through the BFF.
- The original run recorded that no stack was running, and TT-002 did not allow starting one (task scope: the E2E smoke test is out). The check exists in the project and could not run because its required environment was missing, so the correct status is BLOCKED. The old NOT AVAILABLE was wrong.

### Android instrumented tests: NOT AVAILABLE → BLOCKED

Final status: BLOCKED.

- The instrumentation runner and androidTest dependencies are configured: `android/app/build.gradle.kts:35` sets `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"`, and `android/app/build.gradle.kts:108-111` declares the `androidTestImplementation` dependencies (versions in `android/gradle/libs.versions.toml:35,58-59`). `android/settings.gradle.kts:23` includes only `:app`.
- No instrumented test source directory or test cases currently exist: `android/app/src/` contains only `debug`, `main` and `test`. The directory `android/app/src/androidTest/` does not exist, and no `androidTest*` directory exists anywhere under `android/` outside build output.
- No emulator or system image is available in `.tools\android-sdk`: it contains `build-tools`, `cmdline-tools`, `licenses`, `platform-tools` and `platforms`. It has no `emulator` and no `system-images` directory. The androidTest dependencies are not in the offline Gradle cache (section 4, `lintDebug`).
- No Gradle task or test was run for this correction. The Android Gradle Plugin would normally register an instrumented test task (`connectedDebugAndroidTest`) for this module. That registration was not confirmed, because Gradle was not run.
- History of the classification: the original report said NOT AVAILABLE with the reason "no emulator or system images". The first correction kept NOT AVAILABLE and reworded the reason, on the ground that the project contains no instrumented test sources, and it documented BLOCKED as the other possible reading. The human then explicitly approved BLOCKED: the instrumented-test setup (runner and dependencies) is configured in the project, and it could not run in this environment because no emulator or system image is available.
- What BLOCKED does not mean here: it does not mean that instrumented test cases exist and only wait for a device. No instrumented test exists, and none was run. With an emulator and cached dependencies, the task would currently execute zero tests.
