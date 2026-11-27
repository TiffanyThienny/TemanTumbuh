# ADR 0015: Migration and seed safety gate

Status: accepted (2026-11-21; human decisions K2′ in TT-018 §11, A1–F1 and K1–K8 in TT-019 Batch F1). Implemented in TT-019 (CP1-01…04 and Batch F1); updated by TT-019 Batch F1-FIX (2026-11-21, K-F01, K-F03a/b, K-F04, K-F78) and Batch FINAL (2026-11-21: R-01 session invariant, F-07/F-08 gate under the lock). Supersedes TT-018 §11 on the existing-data scope (tables only) and TT-018 §12 on which seed subcommands check their target (only `migrate` and `admin`).

## Context
- Before TT-019 the API and every `seed` subcommand ran `db.Migrate` on whatever `DATABASE_URL` pointed to, without a lock.
- One local PostgreSQL cluster (devstack, port 5432) holds the protected local main database `temantumbuh_utf8`, an old empty database `temantumbuh` and, later, `temantumbuh_demo` and `temantumbuh_dev_utf8`. A PostgreSQL 18 server on 5433 belongs to something else.
- The devstack cluster's default encoding on Windows is WIN1252, which rejects emoji in the reference content.
- `embedded-postgres` (used by devstack and the tests) deletes the whole data directory when `PG_VERSION` is missing or does not match (`os.RemoveAll` in `cleanDataDirectoryAndInit`).
- The old `seed.Demo` reused any account that already had a demo email (`ON CONFLICT … DO UPDATE`) and verified the demo teacher with any Admin, active or not.

## Decision
### Schema status and startup
- `platform.MigrationStatus` inspects a database in one READ ONLY transaction. It never creates anything.
- **States:**
  - **NEW:** no application object, and `public.schema_migrations` is absent or empty.
  - **MANAGED:** every embedded migration is applied, according to the ledger. MANAGED means "the ledger is complete"; the tables themselves are not verified (F-05).
  - **MANAGED_PENDING:** the applied versions are a prefix of the embedded list.
  - **MISMATCH:** an unknown version, or a gap.
  - **FOREIGN:** objects exist without a usable ledger.
- **Application objects** (extension members excluded):
  - schemas other than `public`, including empty ones;
  - tables, partitions, materialized views, foreign tables;
  - views, sequences, standalone composite types;
  - functions, procedures and aggregates;
  - domain, enum, range, multirange and base types;
  - event triggers;
  - extensions other than `plpgsql` and `btree_gist` (strict, K4).
- **Existing data:** `EXISTS … LIMIT 1` on every table, partition and materialized view.
  - A foreign table is never queried, so the result is `UNKNOWN`.
  - Any error is `UNKNOWN`.
  - `UNKNOWN` is a refusal.
- **`cmd/api` never migrates and never seeds.** `CheckStartup` = status + `CheckCompat` (MANAGED **and** UTF8). Anything else stops the process with the exact `seed migrate` command to run.

### Seed command (`internal/seedcmd`)
- **Every subcommand** requires:
  - `-expect-db`, equal to `current_database()`;
  - `-expect-port`, equal to `current_setting('port')`;
  - an explicit `APP_ENV`: `development` or `test`. **`production` is always refused; there is no override.**
  - a local server address;
  - UTF8.

  Missing inputs exit 2 before any connection; `APP_ENV` other than development/test exits 3 before any connection. Refusals exit 3 with nothing changed. There is no read-only exception: `migrate -plan` needs the same inputs (K-F03a). No flag has a hidden default.
- **`migrate`** is the only path that changes the schema:
  - it accepts only NEW and MANAGED_PENDING;
  - it requires `-confirm-existing-data <database name>` when the database holds data;
  - `-plan` applies nothing (read-only status only). It exits 0 when it would apply or is up to date, and 3 with "plan: would refuse: …" when the gate would refuse (K-F03b);
  - the preflight reminds you to back up with `pg_dump` (backup is a documented procedure, not enforced by the tool, A6).
- **`reference`, `admin` and `demo`** require MANAGED + UTF8 (`CheckCompat`) and never migrate.
- **`admin`:**
  - `seed.CreateAdmin` is one `INSERT … ON CONFLICT (lower(email)) DO NOTHING` on `users_email_lower_uq`. It never changes an existing account; an existing email is refused, and an existing Admin's id is shown.
  - `seed.ResetAdmin` needs `-admin-id` and `-confirm-reset-admin <same email>`. It runs one transaction with `SELECT … FOR UPDATE`; id, role `ADMIN` and email must match; `UPDATE … WHERE id AND role='ADMIN'` must change exactly one row, otherwise the transaction is rolled back.
  - The reset ends **all** sessions of that Admin (K-F01, option A): `token_version+1` makes every existing access token invalid, and every active refresh token of that Admin is revoked in the same transaction. If the revocation fails, the whole reset is rolled back. Other accounts are not touched.
  - **Session invariant (R-01 closed, TT-019 Batch FINAL; no migration, no API contract change).** Every path that changes a user's password or bumps `token_version` (password change, suspension, Admin reset) locks the user row `FOR UPDATE`, bumps `token_version` and revokes that user's refresh tokens in one transaction. Re-activating a suspended account (`admin.go`) also locks the row `FOR UPDATE` but needs no bump or revocation: suspension already revoked everything, and it ends no session. Login and refresh lock the same row `FOR SHARE` before they issue tokens:
    - **login** checks the password without a lock (bcrypt is slow), then, in one transaction, locks the row, re-reads it and issues the tokens only if the stored hash is still the one it checked (and the account is ACTIVE). A reset that committed first makes the login fail with 401 `INVALID_CREDENTIALS`; a login that locked first commits first, and the reset (which waits) then revokes the refresh token it issued, while its access token carries the old `token_version`;
    - **refresh** locks the user row before the token row, the same order (users, then `refresh_tokens`) as the writers, so it never deadlocks with a reset: the reset either waits for it and revokes the new token, or runs first and the refresh finds its token revoked.
  - Result: no session based on the old password survives a successful reset. Tested deterministically (test-only triggers and advisory-lock gates) in `TestLoginResetAdminRace`, `TestLoginResetAdminSequential` and `TestSeedAdminResetRaceWithRefresh`; `TestTokenVersionBumpsRevokeRefreshTokens` scans every non-test Go file under `backend/internal` and `backend/cmd` and fails if a file bumps `token_version` (written as `token_version = token_version + 1`) more often than it revokes that user's refresh tokens, or if the number of bumps changes from 3. It is a textual guard: a bump written in another form is not detected. No automatic retry exists; a reset still fails cleanly (rolled back) on any database error.
  - Not changed (P-01, separate task): refresh tokens do not store `token_version`; the invariant above is what keeps them consistent.
  - Emails are trimmed, lower-cased and validated before connecting.
- **Passwords** come only from `SEED_PASSWORD`. The `-password` flag is refused (exit 2) because it would be visible in the process list.
- **`demo`:**
  - It writes **only** to a database named exactly `temantumbuh_demo`, with `APP_ENV=development`. Any other name is refused, whatever the flags.
  - Everything runs in one read-write transaction, in this order:
    1. `lock_timeout` 10 s;
    2. transaction-scoped `pg_advisory_xact_lock`;
    3. `LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE` (registrations wait; reads continue);
    4. database name re-checked;
    5. preflight: no account may use a reserved demo email (an existing one is never taken over); an ACTIVE Admin (the oldest) is required; existing parent/teacher accounts need `-confirm-existing-data temantumbuh_demo`;
    6. checksum snapshot;
    7. `seed.Demo` with plain INSERTs in the caller's transaction;
    8. verification by id: both accounts, the profile with `verified_by`, exactly one service and exactly five slots for the demo teacher, and no other row changed.
  - Any failure rolls everything back, and the lock is released at commit or rollback.

### Migration runner
- **Every call is gated (F-07/F-08 closed, TT-019 Batch FINAL).** `Migrate(ctx, files, MigrateRequest{Input, Confirm, Preflight})` has no ungated form. In this order:
  1. `CheckGateInput` on the request (missing input or a non-development/test `APP_ENV` refuses before the lock);
  2. a session advisory lock on one dedicated connection for the whole run, with a 60 s wait;
  3. under the lock, the read-only status is read again on that connection and the full gate (`CheckMigrationGate`: database, port, local server, UTF8, state, existing data and its confirmation) is applied to it;
  4. an up-to-date database returns without change (for example when another process migrated while this one waited);
  5. if the caller passed its `Preflight`, any difference (state, ledger, pending, existing data, application objects, server identity) refuses with `ErrStateChanged`;
  6. only then is `public.schema_migrations` created if absent, and the pending files are applied.
- A refusal returns a `*GateError` (exit 3 in `seed migrate`) and creates nothing: no ledger, no object. MISMATCH/FOREIGN refusals also match `ErrSchemaMismatch`.
- `seed migrate` passes its own preflight, so a database that changed between `-plan`/preflight and the lock is refused. Tests migrate through the same gate (`testMigrateRequest`); the shared test database is a UTF8 database of its own (`tt_harness`), because the embedded cluster's `postgres` database has the OS default encoding.
- The ledger is still re-read inside the lock and unknown or gapped ledgers are refused (`ErrSchemaMismatch`, defence in depth).
- Each file is applied in its own transaction with `SET LOCAL search_path TO public`.
- Accepted limit: the advisory lock excludes other migrators, not ordinary writers. Data written by the application between the status read under the lock and the first migration file is not detected; that is why a `pg_dump` before migrating a database with data stays mandatory.

### devstack
- **Before `pg.Start()`:** `CheckDataDir` refuses a non-empty `pgdata` whose `PG_VERSION` is missing, unreadable or not exactly `16` or `16\n`, so the library can never wipe it (K8, F-02). Absent or empty → new cluster; exactly `16` or `16\n` → reuse.
  - The comparison is byte for byte (no trimming): `16\r\n`, ` 16`, `16 \n`, `16\n\n`, a BOM, an empty file and other versions are refused. embedded-postgres v1.34.0 (`dataDirIsValid`) only strips one trailing `\n` and would wipe a folder with any of those contents. The rule is deliberately stricter than the library, so everything it accepts is also reused by the library (`TestCheckDataDirMatchesLibrary`). Re-audit it whenever the library version changes.
  - Accepted limit (TOCTOU): a file changed between the check and `Start` is not detected.
  - The library always deletes and re-extracts `<-data>/pgruntime` (its binaries) on start, independent of this check (F-11). `-data` must be a folder used only by devstack.
- **Unchanged library behaviour:** the embedded configuration is unchanged. When the cluster is created for the first time, the library itself creates the database `temantumbuh` (cluster default encoding). On an existing cluster it creates nothing.
- **After start:**
  1. `VerifyCluster` checks `data_directory`, port and major version 16.
  2. `EnsureDevDatabase` reads `pg_database` and, if `temantumbuh_dev_utf8` is absent and `-ensure-dev-db` is true (default), issues exactly one `CREATE DATABASE … TEMPLATE template0 ENCODING 'UTF8'`. No retry on any error (K5), no ALTER, no DROP, and no other database is touched.
  3. An existing non-UTF8 `temantumbuh_dev_utf8` stops devstack.
  4. `DATABASE_URL` is printed only when that database exists and is UTF8.

## Reason
Fail-closed defaults: running the API needs no migration permission, and migrating needs explicit, server-verified inputs. One compatibility rule serves the API and every seed. Demo data can never reach the main database. The library's destructive re-initialisation is guarded.

## Consequences and limitations
- A new database needs `seed migrate` before the API starts (workflow in `docs/setup/local-development.md`).
- Every later migration of a database with data needs `-confirm-existing-data`. A `pg_dump` before migrating any database with real data stays mandatory, because the confirmation prevents accidents, not intent.
- **The local-server check cannot detect an SSH tunnel:** a remote server reached through a tunnel reports a loopback address. `APP_ENV` is set by the operator.
- `SEED_PASSWORD` is readable by other processes of the same OS user while the command runs.
- The demo seed cannot be re-run on the same database; recreate `temantumbuh_demo` (separate approval).
- **Old binaries:** a backend binary built before TT-019 still migrates at startup without a lock. Every running old binary must be replaced (restart approved by the human) **before migration 0002 exists**; never run an old binary against a database migrated by a newer one.
- **A data folder with exactly `PG_VERSION 16` but otherwise corrupted contents** is still reused by the library; back up `.tools\devdata-local` before using devstack on it.
- **Docker Compose is not verified** (K-F04). The local-server check uses the server-side address (`inet_server_addr()`); through a published container port this may not be a loopback address, in which case every `seed` subcommand refuses. Compose also creates `temantumbuh`, not `temantumbuh_dev_utf8`. Until this is verified (separate approval), migrations and seeds are documented only for devstack. The gate is not relaxed for Docker.
- **Object inventory scope (F-06):** large objects, operators, collations, text-search objects, casts and conversions, foreign-data wrappers and foreign servers created without an extension, and publications/subscriptions are not inventoried. A database holding only such objects is reported NEW/EMPTY.
- **F-07/F-08 (K-F78) closed in TT-019 Batch FINAL** (see "Migration runner"). Still required before migration 0002 exists: every running backend binary built before TT-019 must be replaced (restart approved by the human), and migration 0002 itself needs its own approval.
