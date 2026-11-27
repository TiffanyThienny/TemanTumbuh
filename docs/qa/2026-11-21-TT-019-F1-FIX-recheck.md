# QA re-check: TT-019 Batch F1-FIX delta after review (R-02, R-06)

- **Date:** 2026-11-21 (local time UTC+7), about 09:15–09:25
- **Runner:** `tt-qa-runner` (independent)
- **Previous QA:** `docs/qa/2026-11-21-TT-019-F1-FIX.md` (not modified)
- **Review:** `docs/reviews/2026-11-21-TT-019-F1-FIX.md` (R-01, R-02, R-06)
- **Evidence (read-only):** `.tools/audit/TT-019-F1-FIX/20261121T005754Z/` (`after/` and `manifest-after.csv` = state at my QA run); `.tools/audit/TT-019-F1-FIX/20261121T021142Z-delta/` (`before/` and `manifest-before.csv`, 6 files)
- **Scope:** hashes, file diffs, PowerShell parse, whitespace. No tests were needed and none were run. No database, service, Docker, `cmd/seed`, `cmd/api` or `cmd/devstack` was used. `seed-admin.ps1` was not executed. Diffs were made with GNU `diff`/`cmp` from Git Bash; no git command was used.
- **Verdict:** **PASS WITH NOTES**

## 1. Hashes (`Get-FileHash -Algorithm SHA256`)
| Check | Result |
|---|---|
| Delta `before/` copies vs delta `manifest-before.csv` | 6/6 OK: `seed-admin.ps1` FAE77F6CD117…, ADR 0015 9DAD4C5FCC73…, `backend/README.md` 3AC33B268F80…, `local-development.md` 3EB97DE1C56B…, TT-019 task 02DB8EB04D77…, `TASK_BOARD.md` 8614B2488D07… |
| `20261121T005754Z` `after/` copies vs `manifest-after.csv` | 21/21 OK (evidence unchanged; folder still 49 files; F1 folder `20261120T184111Z` still 49 files) |
| Current repo vs `guard-after.csv` (124 rows) | **6 differences**, exactly the announced files: ADR 0015 (75821D8DAF2D… → 9DAD4C5FCC73…), `local-development.md` (3B4AF65523AD… → 3EB97DE1C56B…), `backend/README.md` (F24DDE9122E4… → 3AC33B268F80…), `seed-admin.ps1` (FAE77F6CD117… → F027EB71D345…), TT-019 task file (38AA3650DD7B… → 02DB8EB04D77…), `TASK_BOARD.md` (B42480006205… → 8614B2488D07…) |
| New/deleted files in the guarded tree | 0 deleted; 2 new: `docs/qa/2026-11-21-TT-019-F1-FIX.md` (my earlier report) and `docs/reviews/2026-11-21-TT-019-F1-FIX.md` (the review). Both are expected per the evidence README |
| All Go files plus `migrations/*`, `go.mod`, `go.sum`, `docker-compose.yml`, `e2e/*` vs guard-after | 60 files checked (54 `.go`), 0 differences |
| 21 claimed files vs `manifest-after.csv` | 15 same (all 8 Go files, ADR 0014, ADR 0001, `.env.example`, `erd.md`, `CLAUDE.md`, `README.md`, TT-018 notes); 6 changed = the 6 above |
| Current vs delta `before/` | the 5 doc/tracking files are identical to delta `before/`; only `seed-admin.ps1` differs |

Conclusion: the code under test is byte-identical to the state of my QA run, so the results in `docs/qa/2026-11-21-TT-019-F1-FIX.md` (vet, targeted, full suite, race) still apply to the code.

## 2. Diffs
**R-02, docs only** (`after/` vs current):
- `docs/adr/0015-migration-and-seed-safety-gate.md` (§admin, +1 line). The race bullet's final clause "no Admin session survives a successful reset" now reads "no session that existed before the reset, and no token issued by a concurrent **refresh**, survives a successful reset". A new bullet "**Open (review R-01, separate task):**" says that a login checked with the old password before the reset commits, which stores its refresh token after the commit, keeps a working session. It also states the fix is outside this batch (`users.go`; auth rule/migration).
- `docs/setup/local-development.md`, reset row: "all sessions ended" → "its existing sessions ended", plus "Known gap (ADR 0015, R-01): a login with the **old** password that is in progress while the reset commits can keep a session".
- `backend/README.md` step 3: "ends that Admin's sessions" → "ends that Admin's existing sessions (a login with the old password running at the same moment is a known gap, ADR 0015)".

**R-06** (`seed-admin.ps1`, `after/` vs current and delta `before/` vs current, the same single hunk at line 93):
```diff
-        "seed exit code: $(if ($null -eq $seedExit) { 'n/a (not run)' } else { $seedExit })  (0 ok, 2 usage, 3 refused, 1 error)"
+        "seed admin exit code: $(if ($null -eq $seedExit) { 'n/a (not run)' } else { $seedExit }); script exit code: $($script:scriptExit)  (0 ok, 2 usage, 3 refused, 1 error)"
```
No other line changed.

**Tracking** (`after/` vs current):
- `TASK_BOARD.md`: 1 line changed (TT-019 row: summary text; status still `IN_PROGRESS`).
- TT-019 task file: the status line changed, and 4 work-log rows plus 1 change-log row were added (QA, review, F1-FIX outcome). No other line was removed.

Every change is what the coordinator described; nothing else was found.

## 3. `seed-admin.ps1` parse and exit propagation (static)
- `[System.Management.Automation.Language.Parser]::ParseFile(...)`: **0 errors**, 636 tokens.
- Exit propagation is unchanged:
  - line 23 `$script:scriptExit = 1`;
  - lines 56-58 set it to the preflight's non-zero code;
  - line 75 sets it to the seed's code;
  - line 96 `exit $script:scriptExit` is untouched.
- The new message only reads `$script:scriptExit` inside `finally`, and nothing writes it afterwards, so the printed script exit code equals the actual exit code.
- Run-time behaviour: NOT VERIFIED (the script must not be executed).

## 4. Whitespace (before = `after/`, now = repo)
| File | Trailing blanks | CR | LF | BOM | Final newline |
|---|---|---|---|---|---|
| ADR 0015 | 0 → 0 | 0 → 0 | 100 → 101 | no → no | yes → yes |
| `local-development.md` | 0 → 0 | 0 → 0 | 72 → 72 | no → no | yes → yes |
| `backend/README.md` | 0 → 0 | 0 → 0 | 60 → 60 | no → no | yes → yes |
| `seed-admin.ps1` | 0 → 0 | 0 → 0 | 96 → 96 | no → no | yes → yes |
| `TASK_BOARD.md` | 0 → 0 | 0 → 0 | 17 → 17 | no → no | yes → yes |
| TT-019 task file | 0 → 0 | 0 → 0 | 61 → 66 | no → no | yes → yes |

## Notes
- N-1: The delta backup `20261121T021142Z-delta/before/` already contains the R-02 doc edits (its 5 doc/tracking copies equal the current files). The state before R-02 is preserved only in `20261121T005754Z/after/`, which is the state I diffed against. Nothing is lost, but the delta folder alone does not show the R-02 change.
- N-2: The new ADR text makes code claims about `users.go`. I checked them statically. `login` (lines 162-182) reads the password hash through `s.DB.Pool` and issues tokens via `issueTokens(ctx, s.DB.Pool, …)` outside a transaction. `issueTokens` reads `token_version` at issue time (line 45). The refresh query (line 208) does not read `token_version`. This matches the described R-01 gap. The gap itself is NOT VERIFIED at run time: I wrote no test and none exists. It stays open as a separate task.
- N-3: The only other mention of the old text "seed exit code" outside `docs/qa/` is the review report's R-06 finding, which is history.

## Batas pemeriksaan (limits)
- No tests were run in this re-check. The code is byte-identical to my earlier QA run, so those results carry over; the doc and script changes are not exercised by tests.
- `seed-admin.ps1` was only parsed and read; not executed.
- R-01 is documented, not fixed; it was not reproduced.
- `android/` and `web/` are outside the guard manifest and were not hashed.

## Verdict
**PASS WITH NOTES.**
- The delta contains exactly the 6 announced files. Their changes are what the coordinator described.
- All Go and protected files are unchanged since my QA run, and the evidence folders are intact.
- The script parses with 0 errors and its exit propagation is unchanged.
- Whitespace is unchanged.
- Notes N-1 and N-2 are informational. R-01 remains open.
