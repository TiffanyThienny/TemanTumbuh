# TT-026 step 5B: runtime re-verification of F1 (PARENT Rina only)

- **Task:** [TT-026](../../.collaboration/tasks/TT-026-demo-api-testing.md). Follows [TT-026-PARENT-RINA-AUTH-TEST.md](TT-026-PARENT-RINA-AUTH-TEST.md) (step 5A, and F1 in section 7).
- **Date:** 2026-11-29.
- **Timeline:** preflight 16:47–16:49 +07; login and logout 18:25:50; 16 GET 18:26:51–18:26:52; post-test audit 18:29–18:30.
- **Approval:** the human approved a limited re-run with the PARENT Rina demo account, to check that helper revision 2 reads and validates the 403 bodies.
- **Target:** demo API `http://127.0.0.1:8081`, PID 4756 (started 2026-11-28 22:06:59, not restarted). The primary API (PID 31272, port 8080) was not called.
- **Account:** `parent.rina@demo.temantumbuh.local` only.
- **Run by:**
  - The human ran `login-rina.ps1` (password typed hidden) and `get-rina.ps1` revision 2 in their own terminal.
  - The main session ran the preflight and the post-test audit.
  - The console output of the two helpers was not shown to the main session. The human reported `get-rina.ps1`: 16/16 PASS, exit code 0. The evidence below comes from the files and logs the run left behind.
- **Not in this report:** the password, tokens, the Authorization header and response bodies.

## 1. Preflight (all passed before the login)

| Check | Result |
|---|---|
| Demo API process | PID 4756 running, listening on `127.0.0.1:8081` |
| Primary API process | PID 31272 running on 8080; not contacted |
| `GET /api/v1/health` (8081) | 200 `{"status":"ok"}` |
| `GET /api/v1/health/ready` (8081) | 200: postgres, redis and mongo `up`; midtrans and fcm `not_configured` |
| Helpers present | `login-rina.ps1` (unchanged since step 5A), `get-rina.ps1` revision 2, `rina-validate.ps1`, `test-rina-validate.ps1` |
| Offline mock test | 35 scenarios, 35 as expected, 0 mismatches, exit 0 |
| Old token | none; the `tokens` folder was empty |
| Snapshot `scratchpad\tt026\s5b-before\` | all stores, plus user and refresh-token detail, log baseline (29598 bytes / 208 lines, which includes the 2 preflight GETs) and processes |

`s5b-before` compared with the previous state (`s5a-after`):
- PostgreSQL, Redis and storage were identical.
- MongoDB differed only in the internal `config` database (sizeOnDisk 36864 → 73728). That is MongoDB's own session store, not `temantumbuh_demo` or `temantumbuh`. It was background activity, not caused by this task.

Helper hashes at the audit were identical to the preflight values (SHA256 prefixes):

| Helper | Hash |
|---|---|
| `login-rina.ps1` | `5EEFF846…` |
| `get-rina.ps1` | `C5DF44D1…` |
| `rina-validate.ps1` | `CFE5CFEC…` |

So the run used revision 2.

## 2. Login and logout

| Evidence | Result |
|---|---|
| Demo API log | `POST /api/v1/auth/login` 200 at 18:25:50.299; `POST /api/v1/auth/logout` 204 at 18:25:50.891 |
| Role PARENT | `login-rina.ps1` saves the token only when the login response says role PARENT, status ACTIVE and the same email. The token file existed after the run, so that check passed. `GET /me` then confirmed PARENT/ACTIVE |
| Refresh token | 1 new row for Rina: created 18:25:50.244, `revoked_at` 18:25:50.884 (revoked by the logout), expires 2026-12-29 |

## 3. The 16 authenticated GETs (`get-rina.ps1` revision 2, `responses-5a\summary.txt` written 18:26:52)

| Test | HTTP | Body bytes | Result |
|---|---|---|---|
| me | 200 | 239 | PASS |
| me-orders | 200 | 8167 | PASS |
| me-library | 200 | 5142 | PASS |
| me-subscription | 200 | 13 | PASS |
| me-subscriptions | 200 | 594 | PASS |
| me-bookings | 200 | 4205 | PASS |
| notifications | 200 | 7277 | PASS |
| notifications-unread | 200 | 21 | PASS |
| notifications-prefs | 200 | 509 | PASS |
| learning-sessions | 200 | 1944 | PASS |
| learning-session-one | 200 | 246 | PASS |
| simulation-config | 200 | 5366 | PASS |
| material-detail | 200 | 808 | PASS |
| material-download | 200 | 888 (`%PDF`) | PASS |
| deny-teacher-dashboard | 403 | **74** | PASS |
| deny-admin-dashboard | 403 | **74** | PASS |

- **Result:** 16 of 16 PASS. The human reported exit code 0. `Get-RinaExitCode` returns 0 only when 16 results are present and all of them pass.
- **Consistency with step 5A:** the 200 responses have the same sizes and field names as in step 5A.

## 4. F1: is `FORBIDDEN` verified at runtime?

**Yes, through the revision 2 validator. The literal body was not stored, by design.**

**What the validator requires.** `Test-RinaResponse` in `rina-validate.ps1` starts at FAIL and reaches PASS for a JSON test only through this sequence:

1. `$Status -is [int]` and equal to 403.
2. `Read-JsonBody` rejects an empty body, a whitespace-only body, invalid JSON, and anything that is not a JSON object (`ConvertFrom-Json -ErrorAction Stop`).
3. The check `($j.error.code -is [string]) -and ($j.error.code -ceq 'FORBIDDEN')` must return exactly `$true`. A throw, `$null`, a non-boolean or `$false` is FAIL.

The offline mock test proves that each of these conditions fails on its own: an empty body, broken JSON, another code, lowercase `forbidden`, a numeric code, a missing `error` object, and status 200 instead of 403.

**Runtime evidence from this run, for both endpoints:**
- HTTP 403. This is in the summary and in the demo API log (`/api/v1/teacher/dashboard` 403, `/api/v1/admin/dashboard` 403).
- The body was not empty: 74 bytes. In step 5A it read as 0 bytes.
- The body parsed as a JSON object with the top-level field `error`; the summary shows `fields=[error]`. `Get-FieldNames` runs only after `Read-JsonBody` succeeded.
- The result was PASS. Given steps 1–3, this means the body check returned `$true`, so `error.code` was the string `FORBIDDEN` in exact case.
- Cross-check: the backend's envelope for `auth.RequireRole` (`httpx.Forbidden("Peran Anda tidak memiliki akses")`, with `details` omitted when empty) is `{"error":{"code":"FORBIDDEN","message":"Peran Anda tidak memiliki akses"}}`, which is exactly 74 bytes in UTF-8.

**Limit.** The value of `error.code` was not written to disk, because the helper stores only field names, never values. The proof is therefore the validator's PASS together with the 74-byte size, not a stored copy of the body.

**F1 status: FIXED and VERIFIED AT RUNTIME (2026-11-29, step 5B).** The historical step 5A result stays as recorded: 403 at runtime, `FORBIDDEN` verified statically only.

## 5. Request audit (demo API log, lines after the 208-line baseline)

| Check | Result |
|---|---|
| New log lines | 18, all `msg=http` |
| `POST /auth/login` 200 | exactly 1 |
| `POST /auth/logout` 204 | exactly 1 |
| GET | exactly 16, the routes in section 3 |
| Other POST, PUT, PATCH, DELETE | 0 |
| `/auth/refresh` | 0 |
| WARN or ERROR lines | 0 |
| Primary API (8080) | `.tools\backend-local.log` was last written at 15:04:04 (44311 bytes) and has not changed since, so no request reached it. Both helpers refuse any target other than `http://127.0.0.1:8081`, and `temantumbuh_utf8` is identical |

The 2 preflight GETs (`/health`, `/health/ready`) are before the baseline and are not counted above.

## 6. Snapshot comparison (`s5b-before` vs `s5b-after`)

| Store | Change | Cause | Expected |
|---|---|---|---|
| `temantumbuh_demo` PostgreSQL | `refresh_tokens` 1 → 2; no other table changed | The login inserted Rina's refresh token. It was revoked by the logout 0.64 s later | yes |
| Users (all 9 rows: hash, `token_version`, every other column) | identical | — | yes |
| `temantumbuh_utf8` (primary) | identical | — | yes |
| MongoDB `temantumbuh_demo` and `temantumbuh` (including `config`) | identical | The learning GETs only read | yes |
| Redis db0 and db1 | identical (db1 still 12 keys) | The two public cache keys these GETs fill (`tt:v1:material:3ae11646-…`, `tt:v1:simulation:config`) already existed from step 5A, so nothing new was written | yes |
| `.tools\devstorage-demo`, `.tools\devstorage-local` | identical | The download only reads | yes |
| API processes | PID 4756 and 31272, same start times | Not stopped or restarted | yes |

**Unexpected changes: none.**
- Before the test, `refresh_tokens` held 1 row: the revoked step 5A token.
- After the test it holds 2, both revoked.
- No active refresh token exists for any demo account.

## 7. Clean-up and local files

- `scratchpad\tt026\tokens\rina.token` was deleted after the audit. The folder is empty, including hidden files. The token's content was never shown.
- `responses-5a\` contains only `material-download.pdf` (888 bytes) and `summary.txt`. Both were rewritten by this run and replace the step 5A copies; section 3 records the step 5A values.
- Since 18:20, the only other file that changed under `scratchpad\tt026` is `demo-api.log`, apart from the snapshot folders.

## 8. Confirmations

- **Accounts:** only Rina was used. No other PARENT, TEACHER or Admin account was logged in or tested.
- **Passwords and data:** no password reset; no change to demo business data.
- **Code and configuration:** no change to the backend, web, Android, the schema, migrations, seeds or configuration. The helpers were not edited in this step.
- **Primary environment:** not touched (primary API, `temantumbuh_utf8`, MongoDB `temantumbuh`, Redis db0, `.tools\devstorage-local`).
- **Demo API:** still running (PID 4756).

## 9. Next steps (each needs separate approval)

- Tests of the other demo accounts (Budi, Sari, Dodi, teachers, Admin).
- Refresh-token flow and write requests.
- Android or web against the demo API.
- Stopping the demo API.
