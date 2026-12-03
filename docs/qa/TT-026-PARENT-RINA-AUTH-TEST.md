# TT-026 step 5A: authenticated test of the PARENT Rina demo account

- **Task:** [TT-026](../../.collaboration/tasks/TT-026-demo-api-testing.md)
- **Date:** 2026-11-29
- **Target:** demo API `http://127.0.0.1:8081` (PID 4756) on the demo stores only (`temantumbuh_demo` in PostgreSQL and MongoDB, Redis db1, `.tools\devstorage-demo`). Nothing was sent to the primary API on 8080.
- **Account:** `parent.rina@demo.temantumbuh.local` only. No other account was logged in or tested.
- **Run by:**
  - The human ran `login-rina.ps1` with the password typed hidden.
  - `get-rina.ps1` then ran against the token that the login saved.
  - The main session ran the after-checks and the snapshot.
- **Not in this report:** the password, tokens, response headers, response bodies or any personal values. JSON responses were parsed in memory and not saved. Only the downloaded PDF and a summary of field names were stored.

## 1. Requests actually sent

From the demo API log (`scratchpad\tt026\demo-api.log`):

| Time (+07) | Request | Status |
|---|---|---|
| 16:20:26 | `POST /api/v1/auth/login` | 200 |
| 16:20:26 | `POST /api/v1/auth/logout` (the refresh token from that login) | 204 |
| 16:22:17 to 16:22:19 | 16 × `GET` (table below) | see below |

- **Totals:** 1 login, 1 logout, 16 GET.
- **Not sent:** any refresh, PUT, PATCH or DELETE, and any other POST.

## 2. Results (16 of 16 passed, with the limit noted for the last two rows)

| Test | Endpoint | HTTP | Check | Result |
|---|---|---|---|---|
| me | `GET /me` | 200 | role PARENT, status ACTIVE, no teacher profile | PASS |
| me-orders | `GET /me/orders` | 200 | `meta.total` = 12 | PASS |
| me-library | `GET /me/library` | 200 | 6 items, all `source` PURCHASE | PASS |
| me-subscription | `GET /me/subscription` | 200 | `data` = null (no active subscription) | PASS |
| me-subscriptions | `GET /me/subscriptions` | 200 | total 1, status EXPIRED | PASS |
| me-bookings | `GET /me/bookings` | 200 | `meta.total` = 4 | PASS |
| notifications | `GET /notifications` | 200 | total 41, 20 on the first page | PASS |
| notifications-unread | `GET /notifications/unread-count` | 200 | count = 11 | PASS |
| notifications-prefs | `GET /notifications/preferences` | 200 | 7 items | PASS |
| learning-sessions | `GET /learning/sessions` | 200 | `meta.total` = 8 (MongoDB) | PASS |
| learning-session-one | `GET /learning/sessions/5431a034-…` | 200 | same id returned | PASS |
| simulation-config | `GET /simulation/config` | 200 | `mode` SIMULATED, disclaimer present | PASS |
| material-detail | `GET /materials/3ae11646-…` | 200 | `access.owned` and `access.can_download` true | PASS |
| material-download | `GET /materials/3ae11646-…/download` | 200 | 888 bytes, starts with `%PDF` | PASS |
| deny-teacher-dashboard | `GET /teacher/dashboard` | 403 | status 403 | PASS (status only, see 2.1) |
| deny-admin-dashboard | `GET /admin/dashboard` | 403 | status 403 | PASS (status only, see 2.1) |

- Each route was checked against `backend/internal/app/server.go` before it was sent.
- Field names returned match the shapes in `docs/api/api.md` (recorded in `summary.txt`).
- No email, `@`, `Bearer`, `Authorization` or token-like string appears in the summary.

### 2.1 Limit of the two 403 checks

The script was also meant to check that the body is `{"error":{"code":"FORBIDDEN"}}`, but that check did not run:
- Under Windows PowerShell 5.1, `Invoke-WebRequest` had already consumed the error body when the `WebException` was caught, so the script read 0 bytes.
- `ConvertFrom-Json` on an empty string returns `$null` without an error, so the body check was skipped and only the status was compared.

**Status 403 is verified at runtime. The `FORBIDDEN` code is verified statically only:**
- `auth.RequireRole` (`backend/internal/auth/auth.go:205-219`) fails with `httpx.Forbidden(...)`.
- `httpx.Forbidden(...)` sets code `FORBIDDEN`.

This historical result stays as recorded. The helper was fixed afterwards and verified offline only, see section 7 (F1).

## 3. Side effects (snapshot `reset-after` vs `s5a-after`)

| Store | Change | Expected |
|---|---|---|
| `temantumbuh_demo` PostgreSQL | `refresh_tokens` 0 → 1. The single row is Rina's, created 16:20:26.158, `revoked_at` 16:20:26.826 (revoked by the logout), expires 2026-12-29. No other table changed. All 9 `users` rows are identical (hash, `token_version` and all other columns) | yes |
| Redis db1 (demo) | 10 → 12 keys: `tt:v1:material:3ae11646-…` and `tt:v1:simulation:config` (public cache-aside) | yes |
| MongoDB demo and primary | identical | yes |
| `temantumbuh_utf8` | identical | yes |
| Redis db0 | identical | yes |
| `.tools\devstorage-demo`, `.tools\devstorage-local` | identical | yes |

- Login does not write `last_login` or an audit row in this code version, and none appeared.
- The access token was not revoked by the logout (by design, `users.go:296`). It expired at most 15 minutes after the login (about 16:35).

## 4. Local files after the test

- `scratchpad\tt026\responses-5a\` contains only:
  - `material-download.pdf`: 888 bytes, `%PDF`, SHA256 `688F9DC4…2AAA`;
  - `summary.txt`: one line per test, with field names only.
- `scratchpad\tt026\tokens\rina.token` was deleted by the main session after the checks. The folder is empty.
- No other file under `scratchpad\tt026` changed during the test, apart from the snapshot folders.

## 5. Findings

| # | Severity | Finding |
|---|---|---|
| F1 | Low (test tool, not a backend bug) | The 403 checks in `get-rina.ps1` compared only the status (section 2.1). **Status: FIXED / VERIFIED OFFLINE (2026-11-29), section 7.** Not yet re-run against the real API |
| — | — | No backend bug found. Every value matched the TT-025 demo data for Rina |

## 6. Not done (needs separate approval)

- Other accounts: Budi, Sari, Dodi (suspended; expected 403 `ACCOUNT_SUSPENDED`), the teachers and the Admin.
- Refresh-token flow and any write request.
- Android or web pointed at the demo API.
- Stopping the demo API (PID 4756 still running).
- Re-running the fixed helper against the demo API (section 7.4).

## 7. F1: fix of the test helper (2026-11-29, offline)

**Status: FIXED / VERIFIED OFFLINE.**
- F1 was a defect in the scratchpad test helper, not in the backend.
- The step 5A results in sections 1–6 are historical and unchanged.

### 7.1 Cause

Two behaviours of Windows PowerShell 5.1 combined:
1. **The error body read as empty.** `Invoke-WebRequest` throws a `WebException` for a 4xx response. Revision 1 then read the body again through `$_.Exception.Response.GetResponseStream()` and got 0 bytes, as observed in this run (the summary records 0 bytes for both 403s). The likely reason is that PowerShell 5.1 has already consumed the stream by then. This was not reproduced against the API.
2. **The empty body produced no failure.** `ConvertFrom-Json` on an empty string returns `$null` without an error; an offline negative control confirmed it. Revision 1 ran the body check only `if ($j)`, so with `$j = $null` the check was skipped and the verdict depended on the status alone. The control also showed that revision 1 rates an empty 403 body as PASS.

### 7.2 Fix (scratchpad helpers only)

All files are in `scratchpad\tt026\`:

| File | Change |
|---|---|
| `get-rina.ps1` | Revision 2 (details below) |
| `rina-validate.ps1` | New. The test definitions and pure validation functions. No network access, no file access, no token |
| `test-rina-validate.ps1` | New. Offline mock test |
| `audit-get-rina.ps1` | Now scans both files |
| `get-rina.ps1.v1.bak` | Copy of revision 1 |

**`get-rina.ps1`, revision 2:**
- Requests go through `System.Net.Http.HttpClient`, which returns 4xx/5xx responses instead of throwing, so the body is read once and in full.
  - Redirects, cookies and proxy are off.
  - The token stays in memory in the request's `Authorization` header.
  - Response headers are not read.
- Every response is judged by `Test-RinaResponse`.
- Exit code:
  - 0 only when all 16 tests pass;
  - 1 when any test fails, a result is missing or the run aborts;
  - 3 when refused.

**Strict validation (`Test-RinaResponse`).** The verdict starts as FAIL and becomes PASS only when all of these hold:
- the status is an integer equal to the expected status;
- for the binary test: exactly 888 bytes and `%PDF`;
- for every JSON test, a body check is defined, and:
  - the body is not empty and not whitespace only;
  - it is valid JSON and a JSON object;
  - the check returns exactly `$true`. A throw, `$null`, a non-boolean or `$false` is FAIL.

**Specific checks:**
- **403 checks:** `error.code -is [string] -and error.code -ceq 'FORBIDDEN'` (case-sensitive).
- **Additional tightening:**
  - the PDF is written only when the download validated;
  - `me-subscription` requires the `data` key to be present.
- **Failure reasons:** fixed texts that never contain response content.

### 7.3 Offline verification

`test-rina-validate.ps1` feeds in-memory mock responses to the real test definitions. Result: exit 0, **35 scenarios, 35 as expected, 0 mismatches.**

| Scenario (each run for `deny-teacher-dashboard` and `deny-admin-dashboard`) | Verdict |
|---|---|
| 403 + `{"error":{"code":"FORBIDDEN"}}` | PASS |
| 403 + another error code | FAIL (body check failed) |
| 403 + empty body (the F1 case) | FAIL (empty body) |
| 403 + broken JSON | FAIL (invalid JSON) |
| 200 when 403 is expected | FAIL (status mismatch) |
| 403 + whitespace only, JSON `null`, JSON array, lowercase `forbidden`, no `error`, numeric code; no response | FAIL |

The remaining scenarios cover the shared validator and the exit-code function:
- `me-orders`:
  - empty 200 body: FAIL;
  - `meta.total` 12: PASS;
  - `meta.total` 11: FAIL.
- `me-subscription`:
  - `{"data":null}`: PASS;
  - `{}`: FAIL.
- `material-download`:
  - 888-byte `%PDF`: PASS;
  - empty body: FAIL.
- `Get-RinaExitCode`: 0 only for 16 of 16 PASS; 1 for one FAIL, a missing result or no results.

**Static checks:**
- All four scripts parse with 0 errors.
- `audit-get-rina.ps1`:
  - 16 routes and 6 groups found in `server.go`;
  - GET only; one `SendAsync`; `Invoke-WebRequest` outside comments: 0;
  - URL `http://127.0.0.1:8081` only;
  - file writes only to `material-download.pdf` and `summary.txt`;
  - no output line references the token, a header or the body; response headers read: 0;
  - every JSON test has a body check.
- Guard: `rina-validate.ps1` contains no network or file call.

### 7.4 What this does not prove

- The fixed helper has **not** been run against the real API. Runtime evidence for `FORBIDDEN` on `/teacher/dashboard` and `/admin/dashboard` with a PARENT token still does not exist.
- The historical result stays: HTTP 403 verified at runtime; the `FORBIDDEN` code verified statically only (section 2.1).
- A runtime check needs a new login, which needs separate approval.

### 7.5 Side effects of the fix

None:
- `get-rina.ps1` and `login-rina.ps1` were not run;
- no HTTP request was sent to 8080 or 8081 (the demo API log stayed at 29233 bytes and 206 lines);
- no login, logout or refresh, and no token used (the token file had already been deleted);
- no change to the backend, web, Android, the repository code, PostgreSQL, MongoDB, Redis, storage or configuration.
