# TT-026: password reset of the 8 demo accounts (temantumbuh_demo)

- **Task:** [TT-026](../../.collaboration/tasks/TT-026-demo-api-testing.md)
- **Date:** 2026-11-29
- **Approval:** the human approved resetting the passwords of the 8 PARENT/TEACHER demo accounts in `temantumbuh_demo` after the TT-025 Phase 4 demo password turned out to be unknown (the Rina login returned 401). The Admin was excluded.
- **Executed by:** main session, with a one-off tool in the session scratchpad (`scratchpad\demoreset\`, not part of the repository).
- **Not in this report:** the password, any hash, any token. The new password is held by the human. It is not stored in the repository, the scratchpad or any log; it reached the tool only through a process environment variable that was removed right after each run.

## 1. Why

`seed demo-data` reads the demo password only from `SEED_PASSWORD` (`backend/internal/seedcmd/seedcmd.go:296-305`). There is no default, and the value was typed hidden in TT-025 Phase 4. A read-only search of the repository, the scratchpad, the session shell outputs, the environment and the PowerShell history found no record of it. That is by design. No supported reset exists for non-Admin demo accounts, and the human chose a direct reset over recreating the demo stores.

## 2. What the tool does (audited before running)

One serializable PostgreSQL transaction on `127.0.0.1:5432/temantumbuh_demo`:
1. It refuses unless `current_database()` is `temantumbuh_demo` and the port is `5432`.
2. It locks (`FOR UPDATE`) every user whose email ends in `@demo.temantumbuh.local`, and requires exactly the 8 expected emails with 4 PARENT and 4 TEACHER. The Admin (`admin@temantumbuh.local`) is outside that filter and is never selected.
3. Per account, it writes a new bcrypt hash: cost 12, its own salt, the same as `auth.HashPassword`. The password is first checked against the same rule as `auth.ValidatePassword`. Then `UPDATE users SET password_hash = …, token_version = token_version + 1 WHERE id = … AND lower(email) = lower(…)`, which must affect exactly 1 row. No other column is changed, including `updated_at`.
4. `UPDATE refresh_tokens SET revoked_at = now() WHERE user_id = ANY(the 8 ids) AND revoked_at IS NULL`.
5. Checks inside the transaction:
   - each new hash verifies against the password with cost 12;
   - `token_version` rose by exactly 1;
   - 0 active refresh tokens remain for the 8;
   - the Admin rows are unchanged (md5 of the full rows).
6. Commit only with `-apply`. `-dry-run` rolls back.

Static audit:
- `go vet` and the build: clean;
- write statements: exactly the two `UPDATE`s above;
- connection: only `127.0.0.1:5432/temantumbuh_demo`;
- password source: only `TT_DEMO_NEW_PASSWORD`;
- password literal in the source, or a print of the password or a hash: none.

## 3. Execution

| Step | Result |
|---|---|
| Before snapshot `scratchpad\tt026\reset-before\` (all stores + per-user detail) | taken |
| Dry run (`-dry-run`) | all checks passed, rolled back; users table identical afterwards |
| Apply (`-apply`) | `COMMITTED`, exit 0 |
| Environment variable removed after each run | yes |

Accounts reset (8 of 8):

| Role | Email | Status (unchanged) | token_version |
|---|---|---|---|
| PARENT | parent.rina@demo.temantumbuh.local | ACTIVE | 0 → 1 |
| PARENT | parent.budi@demo.temantumbuh.local | ACTIVE | 0 → 1 |
| PARENT | parent.sari@demo.temantumbuh.local | ACTIVE | 0 → 1 |
| PARENT | parent.dodi@demo.temantumbuh.local | SUSPENDED | 1 → 2 |
| TEACHER | guru.ani@demo.temantumbuh.local | ACTIVE | 0 → 1 |
| TEACHER | guru.bayu@demo.temantumbuh.local | ACTIVE | 0 → 1 |
| TEACHER | guru.citra@demo.temantumbuh.local | ACTIVE | 0 → 1 |
| TEACHER | guru.dimas@demo.temantumbuh.local | ACTIVE | 0 → 1 |

Refresh tokens revoked: 0, because none existed (the earlier Rina login had failed with 401 and wrote nothing).

## 4. Before/after verification

| Check | Result |
|---|---|
| `temantumbuh_demo` tables changed | only `users` (9 rows before and after) |
| Per user (md5 of `password_hash`; md5 of the row without `password_hash` and `token_version`) | 8 demo accounts: hash changed, `token_version` +1, **no other column changed**. Admin: nothing changed |
| Hash format of the 8 accounts | all `$2a$12$` (bcrypt, cost 12) |
| `refresh_tokens` | 0 rows before and after, 0 active |
| `temantumbuh_utf8` | identical before and after the reset |
| MongoDB `temantumbuh_demo` and `temantumbuh` (document counts, demo ids) | identical |
| Redis db0 and db1 | identical |
| `.tools\devstorage-demo`, `.tools\devstorage-local` | identical |
| Demo API (PID 4756) and primary API (PID 31272) | not stopped, restarted or called by the reset |

## 5. Observation outside the reset

The pre-check compared `temantumbuh_utf8` with the TT-025 baseline (`utf8-baseline-p4.txt`) and found one difference: `refresh_tokens` 14 → 15. The new row belongs to the primary Admin and was created at 2026-11-29 15:03:46 +07. The primary API log shows `POST /api/v1/auth/refresh` at 15:03:47, followed by `GET /api/v1/me`, `/admin/users` and `/admin/dashboard`, which is the web Admin session on localhost:3000 renewing itself. No other rows changed (users, audit logs and notifications since 2026-11-28 22:00: 0). The reset tool never connects to `temantumbuh_utf8`. The before/after comparison for the reset uses the `reset-before` snapshot, taken after that refresh.

## 6. Consequences

- All 8 demo accounts now use the new password. Any older demo access token is invalid (token_version bump); none was in use.
- Dodi stays SUSPENDED. A correct-password login still returns 403 `ACCOUNT_SUSPENDED`.
- No login was performed after the reset. The next authentication test stays limited to Rina (TT-026 step 5A).
