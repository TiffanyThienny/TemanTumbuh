# TT-003: Run TemanTumbuh, live preview, hands-on testing

- **Status:** CANCELLED (superseded by TT-015, decision O6, 2026-11-16)
- **Assigned:** main session / `tt-backend`, `tt-web`, `tt-android` (read-only in Phase A), later `tt-qa-runner`, `tt-reviewer`
- **Created:** 2026-11-14

## Objective
Let the human see TemanTumbuh running on their own computer (web app in a browser, Android app in an emulator or on a phone) and try the features that really exist, with practical copy-paste instructions. Work proceeds in gated phases; each phase starts only after the human's explicit approval.

## Scope
In: feasibility (Phase A), approved local setup (B), live preview with run guide and screenshots (C), manual testing of approved scenarios (D), independent review (E).
Out: bug fixes (bugs are logged as `TT-BUG-NNN`, never fixed without approval), production databases, real user accounts, real payments, FCM to real users, public ports or tunnels, any change to the simulation-only AI rule, agent-definition changes, `.kiro/`, TT-002 files.

## Phase gates
| Gate | Phase | Summary | Status |
|---|---|---|---|
| A | Feasibility | Read-only: read files, check versions and status. No app, server, database, container or emulator started; no tests; no installs, downloads, edits, migrations, seeds or DB writes; no secret values printed | Done 2026-11-16; waiting for Gate A approval |
| B | Setup | Start only the approved services on dev/test data; record startup logs, real ports, health check | Not started; needs approval |
| C | Live preview | Clickable URLs only after the server is confirmed running; real screenshots in `docs/qa/TT-003-evidence/`; run guide `docs/qa/TT-003-RUN-GUIDE.md` | Not started; needs approval |
| D | Manual testing | Execute approved scenarios; per result: steps, expected, actual, status (`PASS`/`FAIL`/`BLOCKED`/`NOT VERIFIED`), evidence, logs, bug ID; automated is labelled as such | Not started; needs approval |
| E | Final review | `tt-reviewer` checks evidence, results and bugs | Not started; needs approval |

## Rules for all phases
No production DB, no real user accounts, no real payments, no FCM to real users, no public ports or tunnels. No installs, downloads, migrations, resets, truncates or source/config edits without the human's approval. AI stays simulation-only. No legacy file is deleted. Never print secrets; env vars are reported by name and set/unset only. Never claim an interaction that was not performed.

## Files allowed to modify (Phase A)
- Main session: `.collaboration/tasks/TT-003-application-preview-manual-testing.md`, the TT-003 row in `.collaboration/TASK_BOARD.md`, and `docs/qa/2026-11-14-TT-003-feasibility.md` (new). `docs/qa/` belongs to `tt-qa-runner`; the main session writes this one file under this task claim and follows that agent's file rules (one new file, name `YYYY-MM-DD-TT-NNN-<topic>.md`), as `.collaboration/AGENT_MATRIX.md` allows.
- `tt-backend`, `tt-web`, `tt-android`: nothing (read-only in Phase A).

## Files NOT allowed to modify
`backend/`, `web/`, `android/`, `e2e/`, `.claude/`, `.kiro/`, `docs/` apart from the new report, every TT-002 file (`.collaboration/tasks/TT-002-baseline-testing.md`, `docs/qa/2026-11-14-TT-002-baseline-testing.md`), the TT-002 board row.

## Dependencies
- TT-002 baseline report (`docs/qa/2026-11-14-TT-002-baseline-testing.md`). TT-002 is IN_REVIEW (awaiting the human's acceptance); it claims no files.
- Human approval at every gate.

## Expected output
Phase A: `docs/qa/2026-11-14-TT-003-feasibility.md` with a readiness table, the shortest realistic path to seeing the app, what will not work, localhost notes, Android options, draft test scenarios, and decisions for the human.

## Acceptance criteria (whole TT-003)
- [ ] Backend, databases, web and Android each run, or their limits are documented.
- [ ] The human received a working web URL and a way to run everything themselves (run guide).
- [ ] Real screenshots exist.
- [ ] Test scenarios were executed with the method reported honestly, with actual results and evidence.
- [ ] Bugs are reported, not fixed.
- [ ] The reviewer has reviewed. The human has accepted the result.

## Test requirements
Phase A: none (no tests are run). Read-only status commands only (`go version`, `node -v`, `java -version`, `adb version`, port checks, `Get-Service`).

## Review required
Yes, in Phase E (`tt-reviewer`, independent from the implementers).

## Known risks
- No Docker, MongoDB or Redis on this machine; see the feasibility report.
- This session has no browser-interaction tool; UI testing is expected to be human-assisted.

## Approval history
| Date | Gate | Decision |
|---|---|---|
| 2026-11-14 | Phase A | Requested by the human (read-only feasibility only) |

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-14 to 2026-11-16 | `tt-backend`, `tt-web`, `tt-android` (read-only) | Phase A feasibility per module: start commands, env vars by name, ports, health routes, seeds, degraded behaviour without Mongo/Redis/Midtrans/FCM, web routes and login flow, font behaviour in `next dev`, Android base URL, emulator needs, screens, draft scenarios. All three were interrupted by an API rate limit and resumed from their saved state. All reported "Changed: none". | Checked key claims against code: `backend/cmd/devstack/main.go:23-43`, `backend/internal/app/server.go:76-77`, `backend/internal/config/config.go:105-110`, `backend/internal/seed/seed.go` `func Demo` (no material inserted, so `tt-android`'s "approved material" claim was wrong: it repeated the comment at line 162), `backend/internal/app/catalog.go:61,269-276` (learning content from PostgreSQL), `android/gradle.properties:8`, `android/local.properties` (only `sdk.dir`). Own read-only status checks: services, ports, PATH tools, versions, browsers, env-file existence, RAM 7.8 GB, VT-x enabled, `HypervisorPresent=False`, no Playwright. Report written: `docs/qa/2026-11-14-TT-003-feasibility.md` |

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-14 | main session | Created; Phase A started; set IN_PROGRESS |
| 2026-11-16 | main session | Phase A complete: feasibility report written; waiting at Gate A for the human's decisions (report section 8). Phase B not started |
| 2026-11-16 | main session | CANCELLED: superseded by TT-015 (O6, approved by the human and recorded in `.collaboration/tasks/TT-005-concept-rules-and-docs.md`). Phases B–E never started. Phase A results and `docs/qa/2026-11-14-TT-003-feasibility.md` are kept as history; the feasibility findings can be reused by TT-015 |
