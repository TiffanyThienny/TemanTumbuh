# Review re-check: TT-019 Batch F1-FIX (R-02, R-06 delta)

- **Date:** 2026-11-21
- **Reviewer:** `tt-reviewer` (independent)
- **Earlier review:** `docs/reviews/2026-11-21-TT-019-F1-FIX.md` (not modified)
- **Verdict:** **APPROVED WITH NOTES**

## 1. Scope and sources
**What I re-checked:**
- the R-02 wording in `docs/adr/0015-migration-and-seed-safety-gate.md` §admin, `docs/setup/local-development.md` (reset row) and `backend/README.md` (step 3);
- the R-06 change in `docs/setup/scripts/seed-admin.ps1`;
- the tracking rows in `.collaboration/tasks/TT-019-cp1-phase1-registration-and-migration-safety.md` and `.collaboration/TASK_BOARD.md`.

**Baselines:**
- `.tools/audit/TT-019-F1-FIX/20261121T005754Z/after/`: the state at my review.
- `.tools/audit/TT-019-F1-FIX/20261121T021142Z-delta/before/` and its `manifest-before.csv`: the state just before the R-06 edit.

The QA re-check `docs/qa/2026-11-21-TT-019-F1-FIX-recheck.md` (PASS WITH NOTES) was read but not used as evidence.

## 2. Method: commands actually run
| Command | Result |
|---|---|
| `diff -u after/<file> <file>` for the 4 doc/script files, the board and the task file | Changes exactly as described in §3 |
| `diff -q` delta `before/` vs now, and `after/` vs delta `before/` | 1. The three doc files are identical between delta-before and now; they changed between after and delta-before (R-02 edit).<br>2. `seed-admin.ps1` is identical between after and delta-before, and changed afterwards (R-06 edit) |
| SHA-256 of the delta `before/` copies vs the delta `manifest-before.csv` | 6/6 match |
| SHA-256 of the guarded tree (124 rows) vs `guard-after.csv` | 6 changed, all in the claim: `TASK_BOARD.md`, the TT-019 task file, `backend/README.md`, ADR 0015, `local-development.md`, `seed-admin.ps1`. **No `.go` file and no other file changed.** New: only the reports `docs/qa/…-F1-FIX.md`, `docs/qa/…-F1-FIX-recheck.md` and `docs/reviews/…-F1-FIX.md` |
| `Parser::ParseFile` on `seed-admin.ps1` | 0 parse errors (not executed) |

**Not run:** tests (none were needed: no code changed), `cmd/*`, the script itself, any database or service, Docker.

## 3. Assessment

**R-02: fixed.** I checked the new wording against `backend/internal/app/users.go`.

The code:
- `login` (161-187) reads `password_hash`, runs bcrypt, then calls `issueTokens` on `s.DB.Pool`, outside any transaction (43-63).
- `refresh` (208-233) does not compare `token_version`.

The new wording:
- **ADR 0015 §admin:**
  - The race sentence now says "no session that existed before the reset, and no token issued by a concurrent **refresh**, survives a successful reset". This is exactly what `TestSeedAdminResetRaceWithRefresh` and `TestSeedAdminResetEndsSessions` prove. It does not over-claim.
  - The new "Open (review R-01, separate task)" bullet states the gap:
    - the window: the login's password is checked before the commit, and its refresh token is stored after it;
    - the cause: login runs outside a transaction, and refresh does not compare `token_version` (P-01);
    - the two fix options, noting that the second is an auth rule plus a migration;
    - the consequence: a reset does not guarantee that a concurrent login with the old password is ended.

  This is accurate and neither over- nor under-claims.
- **`local-development.md`:** the reset row now says "existing sessions ended" and states the known gap. Accurate.
- **`backend/README.md`:** step 3 now says "existing sessions", with the gap and a pointer to ADR 0015. Accurate.

Optional, not required: the ADR could add that the same gap applies to password change through the API (P-05). It is outside ADR 0015's subject, so its absence is not an under-claim.

**R-06: fixed.** The final message is now `"seed admin exit code: …; script exit code: $($script:scriptExit) …"`.
- When the message runs in `finally`, `$script:scriptExit` already holds its final value:
  - 1 by default;
  - the preflight's code after a refusal (line 57);
  - the seed's code after the seed runs (line 75).
- The line only reads the variable.
- `exit $script:scriptExit` (line 96) is unchanged, so exit propagation is unchanged.
- The secret clean-up in `finally` is unchanged.

**R-01, R-03, R-04, R-05:** no code changed (hash check above), so these stay as reported.

**Tracking:**
- Board row and task status are accurate. They say F1-FIX is done, R-01 is open, and F-07/F-08 must be closed before migration 0002, and the status stays IN_PROGRESS.
- The task file's `tt-reviewer` work-log row records:
  - R-01 as confirmed in the code and awaiting the human;
  - R-02 as fixed (docs only, in claimed files);
  - "R-03…R-06 not fixed (optional)".

## 4. Findings
| ID | Severity | File:line | Description | Recommendation | Owner |
|---|---|---|---|---|---|
| RC-01 | LOW | `.collaboration/tasks/TT-019-cp1-phase1-registration-and-migration-safety.md` (work log, `tt-reviewer` row of 2026-11-21) | The row says "R-03…R-06 not fixed (optional)", but R-06 was fixed afterwards (`seed-admin.ps1` changed at 09:11 local, after the delta backup). The row also says only the three R-02 files differ from `manifest-after.csv`, which is no longer true: `seed-admin.ps1` differs as well. No work-log row records the R-06 change or the delta evidence folder `20261121T021142Z-delta`. | Add a work-log row for the R-06 change and the delta evidence, and correct the list to "R-03…R-05 not fixed (optional); R-06 fixed". | main session |

## 5. Status R-01…R-06
| ID | Status |
|---|---|
| R-01 (MEDIUM) | **Open, documented.** The gap is stated accurately in ADR 0015, `local-development.md` and `backend/README.md`. The fix needs `users.go` and is a protected-contract decision for the human (separate task) |
| R-02 (LOW) | **Fixed** |
| R-03 (LOW) | Not fixed (optional; unchanged) |
| R-04 (LOW) | Not fixed (optional; unchanged) |
| R-05 (LOW) | Not fixed (no action required) |
| R-06 (LOW) | **Fixed** (message only; exit propagation unchanged) |
| F-07 / F-08 | Deferred as decided (K-F78). They block migration 0002, as stated in ADR 0015, the board and the task status |

## 6. Not verified / limits
- `seed-admin.ps1` was parsed and read, not executed.
- `android/` and `web/` are not in the guard manifest.
- R-01 remains confirmed by reading the code only.

## 7. Verdict
**APPROVED WITH NOTES.**
- The R-02 and R-06 fixes are correct, and no code changed.
- R-01 remains open by decision.
- One LOW tracking inaccuracy (RC-01).
