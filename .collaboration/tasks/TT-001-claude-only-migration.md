# TT-001: Migrate to a Claude Code-only workflow

- **Status:** DONE
- **Assigned:** main session
- **Created:** 2026-11-14

## Objective
Make every still-valid rule, ownership boundary and role responsibility work from Claude Code alone, with one source of truth per topic, and keep `.kiro/` as an untouched legacy archive.

## Scope
In: `CLAUDE.md`, `README.md` (workflow section), `.collaboration/` (protocol, matrix, board, templates, TT-000 status), `.claude/agents/` (5 subagents), new `.kiro/README.md` legacy notice.
Out: application code, business logic, `docs/**` content, existing `.kiro/` files, Git, real AI.

## Files allowed to modify
`CLAUDE.md`, `README.md`, `.kiro/README.md` (new), `.collaboration/**`, `.claude/agents/**`.

## Files NOT allowed to modify
`backend/`, `web/`, `android/`, `e2e/`, `docs/`, every existing file in `.kiro/`, `.collaboration/handoffs/TT-000-01-claude-to-human.md`.

## Dependencies
Human approval of the Stage B proposal (received 2026-11-14).

## Expected output
Claude Code-only configuration, a verification run, and a final report.

## Acceptance criteria
- [x] Every subagent file has valid frontmatter (`name` = filename, `description`, valid tool names).
- [x] Every path in active files exists (placeholders and intentional "not created" mentions listed separately).
- [x] No active file uses `.kiro/` for live rules; every remaining `kiro` hit is explained.
- [x] No two agents own the same path.
- [x] Every still-valid legacy rule exists in exactly one active file (rule sources: `CLAUDE.md`, `.collaboration/`, `.claude/agents/`; one pre-existing duplicate in `README.md` noted under Known risks).
- [x] Board, task files and handoffs are consistent.
- [x] No application code changed; no `.kiro/` file deleted or changed.
- [x] No secrets in new or edited files.
- [x] Human confirms the 5 subagents appear in `/agents` after restarting Claude Code (manual). Met by a stronger check: the `/agents` wizard has been removed from Claude Code ("The /agents wizard has been removed"), so on 2026-11-14 each of the 5 subagents was invoked through the runtime and returned `INVOKED: <name>` with a correct role summary; the human confirmed the manual verification passed.

## Test requirements
Read-only scripted checks (Node + js-yaml from `web/node_modules`, grep, md5sum, find). `/agents` check is manual.

## Review required
No (no application code, auth, payment, schema or contract change).

## Known risks
- Subagent write limits are enforced by instructions only; frontmatter cannot restrict Write to paths.
- The `@` imports in `CLAUDE.md` load in new sessions. Resolved 2026-11-14: observed in a fresh session (both imports present in the active instruction context).
- `.kiro/steering/temantumbuh.md` still holds the old ownership table (legacy copy, superseded by `.collaboration/AGENT_MATRIX.md`).
- `README.md` line 11 repeats the "Simulasi AI · Mode Demo" label from `CLAUDE.md` (pre-existing human overview; not changed because only the Kiro section was in scope).

## Decisions (approved by the human, 2026-11-14)
- Five subagents: `tt-backend` (backend + database merged), `tt-android`, `tt-web`, `tt-qa-runner`, `tt-reviewer`.
- Main session owns architecture and technical coordination, ADR authoring (after human approval), `docs/checklist.md`, UI/UX direction and design-system decisions, cross-module integration and final verification. This replaces TT-000 decision D3.
- Database rules stay protected inside `tt-backend`; an applied migration is never modified without an approved migration strategy. Revisit a dedicated database agent if database complexity grows.
- TT-000 is CANCELLED, superseded by TT-001; its files are kept as history.
- `.kiro/steering/claude-collaboration.md` stays unchanged as legacy.
- `README.md` Kiro section replaced by the Claude Code workflow.

## Rule migration map
| From (legacy) | To (active) |
|---|---|
| `.kiro/steering/temantumbuh.md`: product, stack, invariants already in `CLAUDE.md` | `CLAUDE.md` (unchanged, single copy) |
| `.kiro/steering/temantumbuh.md`: one transaction for related writes; Redis never authority for authorization/refunds/payouts, no private data under public keys; Midtrans Server Key backend-only; email only with a provider | `CLAUDE.md` Invariants |
| `.kiro/steering/temantumbuh.md`: engineering rules, design rules (accessibility, playful vs professional), storage interface | `CLAUDE.md` Engineering rules |
| `.kiro/steering/temantumbuh.md`: ownership table | `.collaboration/AGENT_MATRIX.md` |
| `.kiro/steering/temantumbuh-collaboration.md`: principles, handoff format, narrow delegation, feature flow, verify delegates | `.collaboration/HANDOFF_PROTOCOL.md` |
| `.kiro/agents/temantumbuh-backend.md` + `temantumbuh-database.md` | `.claude/agents/tt-backend.md` |
| `.kiro/agents/temantumbuh-android.md` | `.claude/agents/tt-android.md` |
| `.kiro/agents/temantumbuh-web.md` | `.claude/agents/tt-web.md` |
| `.kiro/agents/temantumbuh-qa.md` (domain checks, bug format, never claim untested) | `.claude/agents/tt-qa-runner.md` |
| `.kiro/agents/temantumbuh-reviewer.md` + UI review from `temantumbuh-uiux.md` | `.claude/agents/tt-reviewer.md` |
| `.kiro/agents/temantumbuh-architect.md` + design work from `temantumbuh-uiux.md` | Main session (`.collaboration/HANDOFF_PROTOCOL.md` §1, `.collaboration/AGENT_MATRIX.md`) |
| Kiro-only: subagent tool, `/temantumbuh-*` picker, delegation-reality notes, `claude-collaboration.md` | Not migrated (obsolete) |

## Conflicts resolved
- Backend agent `"mode": "simulated"` vs code `"SIMULATED"`: code wins (`tt-backend` uses `SIMULATED`).
- Backend agent "handlers → services → repositories" vs ADR 0001 flat `internal/app`: `tt-backend` follows ADR 0001.
- Backend agent "simulated payments": obsolete; Midtrans Sandbox, mock only in tests.
- Kiro QA wrote tests vs "QA never fixes": implementers write tests; `tt-qa-runner` only runs them.

## Doc–code mismatches (recorded, not fixed)
- `docs/architecture/architecture.md` §3 "Backend layering": describes `modules/<name>` with handler/service/repository; code is flat `backend/internal/app/` (ADR 0001).
- `.kiro/agents/temantumbuh-qa.md`: `docs/qa/acceptance/` and `docs/qa/bugs/` do not exist (acceptance criteria now live in task files; bugs in `tt-qa-runner` reports).
- `.kiro/steering/temantumbuh.md`: ownership table lists a root `.env.example` that does not exist (only `backend/.env.example`, `web/.env.example`).
- `.kiro/agents/temantumbuh-backend.md`: calls `docs/api/` an OpenAPI contract; it is Markdown (`docs/api/api.md`).

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-14 | main session | All edits made directly (no subagents used). After a first check, agent files were trimmed to role-specific rules so no rule is duplicated from `CLAUDE.md`; cache TTL, structured logging and HTTP status codes were kept in `tt-backend` | Scripted checks (Node + js-yaml, grep, md5sum, find with a positive control): frontmatter 5/5 pass; 283 paths exist, 0 missing (12 placeholders, 4 intentional, 5 routes/commands listed separately); ownership 18 paths / 7 owners, no overlap; 43 rule phrases each in exactly one source; board ↔ task files consistent; no secret patterns in 14 files; 11/11 `.kiro` originals unchanged by md5 and only `.kiro/README.md` added; no file under `backend/`, `web/src`, `android/app/src`, `e2e/`, `docs/` changed |
| 2026-11-14 | `tt-backend`, `tt-android`, `tt-web`, `tt-qa-runner`, `tt-reviewer` | Read-only invocation check: confirm invocation, read own definition file, summarise role and limits; no app code, no commands, no edits | All 5 launched by the runtime under their own `subagent_type` and returned `INVOKED: <name>` with a role summary matching `AGENT_MATRIX.md`: 5/5 PASS. Each reported reading only its own `.claude/agents/<name>.md` (self-reported; transcripts not inspected) |
| 2026-11-14 | main session | Fresh-session context check: answered 7 ownership/workflow questions from the active instructions without reading files | `CLAUDE.md`, `.collaboration/AGENT_MATRIX.md` and `.collaboration/HANDOFF_PROTOCOL.md` were present in the session context; all 7 answers matched project rules. Human confirmed the manual verification passed |

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-14 | main session | Created; implemented areas 1–4; set IN_PROGRESS |
| 2026-11-14 | main session | Stage D checks passed; set IN_REVIEW. DONE after the human confirms the 5 subagents in `/agents` |
| 2026-11-14 | main session | Manual verification passed (5/5 subagents invoked via runtime; `/agents` wizard no longer exists; `CLAUDE.md` imports active in a fresh session); all acceptance criteria met; set DONE |
