# TT-004: Concept revision audit and revision plan

- **Status:** DONE
- **Assigned:** main session / `tt-backend`, `tt-android`, `tt-web` (read-only)
- **Created:** 2026-11-16

## Objective
Audit the existing project against the human's revised product concept (three roles, parent-first use for children aged 3–6, child learning profile under the Parent account, Object Detection as the only AI feature, parent PIN/biometric gate before the camera, one-time purchase plus monthly subscription only). Then write a revision plan. This task changes no code and no existing document.

## Scope
In: Phase A, a read-only audit of the docs, backend, Android, web, e2e, `.claude/` and `.collaboration/`. Phase B, a revision plan with proposed task IDs, affected files, owners, dependencies, risks, acceptance criteria and tests.
Out: any implementation, migration, install, model download, start of services or emulators, edits to `CLAUDE.md`, ADRs, agent definitions, `.kiro/`, TT-002 or TT-003 files. Implementation (Phase C) happens only after explicit approval, in new tasks.

## Files allowed to modify
Main session: this task file, the TT-004 board row, `docs/architecture/2026-11-16-TT-004-concept-revision-audit.md` (new).

## Files NOT allowed to modify
Everything else, including `CLAUDE.md`, `docs/adr/`, `docs/api/`, `docs/database/`, `docs/design/`, `.claude/`, `.kiro/`, the TT-002 and TT-003 task files and board rows, and all application code.

## Dependencies
- The human chose (2026-11-16) to hold TT-003 at Gate A unchanged while this audit runs. After the revision plan is approved, the human decides whether TT-003 continues as a baseline preview or is cancelled.
- TT-002 remains IN_REVIEW (human acceptance pending); this task does not depend on it.

## Expected output
`docs/architecture/2026-11-16-TT-004-concept-revision-audit.md`, containing:
- audit sections 1–16 from the human's brief;
- a Phase B revision plan;
- files proposed for modification;
- active task conflicts;
- risks;
- the recommended implementation order.

## Acceptance criteria
- [x] Every important finding has a file path, location, current vs expected, and status (MATCH / PARTIAL / MISMATCH / MISSING / NOT VERIFIED). See report sections 3–10.
- [x] Verified facts, assumptions, recommendations and unverified items are kept apart (report section 17).
- [x] Conflicts with `CLAUDE.md` product rules and with TT-003 are reported with a sequencing proposal (report section 14).
- [x] The revision plan covers the 12 areas from the brief, with task ID, files, owner, dependencies, risk, acceptance criteria and tests (report section 16).
- [x] No file outside "Files allowed to modify" was changed; nothing was started, installed or downloaded (the module agents reported "Changed: none"; the main session wrote only the report and the TT-004 records).
- [x] The human approves the plan before any implementation. The human approved decisions D1–D12 on 2026-11-16 (recorded in TT-005). That approval covers the direction only; each implementation task still needs its own approval.

## Test requirements
None in this task. Read-only commands only.

## Review required
No for the audit itself. Every implementation task that follows will need `tt-reviewer`, because it touches roles, auth, payments, entitlements, schema and contract.

## Known risks
- The concept conflicts with current `CLAUDE.md` product rules: a child is never a profile, and AI is simulation-only with no models. Changing those rules needs the human's approval and ADRs (`HANDOFF_PROTOCOL.md` §7).

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-16 | `tt-backend`, `tt-android`, `tt-web` (read-only) | Concept audit per module against the brief. All three reported "Changed: none" | The main session read the source-of-truth docs (architecture, checklist, ADRs 0002/0003/0006, database docs, api.md, design screens and design system). It re-checked these claims in code: `0001_init.up.sql:2,13,103-111,164,350`, `seed.go:133-136`, `simulation.go:27-32`, `learning.go:189`, `SimulationScreens.kt:219`, `MainActivity.kt:13`, no biometric dependency, `ApiContractTest.kt:215`, `e2e/smoke.ps1:90-91`, `web/src/app/admin/subscriptions/page.tsx:150`, `web/src/app/admin/settings/page.tsx:173-185`, migrations folder. All matched. Report written: `docs/architecture/2026-11-16-TT-004-concept-revision-audit.md` |

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-16 | main session | Created after the human's concept-revision brief; the human chose to hold TT-003 and to store the audit under TT-004 in `docs/architecture/`; set IN_PROGRESS |
| 2026-11-16 | main session | Audit and revision plan written; set IN_REVIEW, waiting for the human's approval of the plan and decisions D1–D11. No implementation started |
| 2026-11-16 | main session | The human approved direction decisions D1–D12 (see `.collaboration/tasks/TT-005-concept-rules-and-docs.md`, "Approval source"). Audit recommendations outside D1–D12 remain unapproved and are listed there as open decisions. All acceptance criteria met; set DONE |
