# Handoff TT-000-01: Claude Code → human

- **Task:** [TT-000](../tasks/TT-000-collaboration-setup.md)
- **From:** Claude Code / main session
- **To:** Human (review, then manual Kiro test)
- **Date:** 2026-11-14

## Scope
Set up the Claude Code ↔ Kiro collaboration system per the approved design (D1–D5).

## Done
Created the protocol, agent matrix, task board and templates; two Claude Code subagents; a Kiro steering pointer; a pointer in `CLAUDE.md`; fixed two wrong rows in the ownership table.

## Files changed
Created:
- `.collaboration/HANDOFF_PROTOCOL.md`
- `.collaboration/AGENT_MATRIX.md`
- `.collaboration/TASK_BOARD.md`
- `.collaboration/tasks/_TEMPLATE.md`
- `.collaboration/tasks/TT-000-collaboration-setup.md`
- `.collaboration/handoffs/_TEMPLATE.md`
- `.collaboration/handoffs/TT-000-01-claude-to-human.md`
- `.claude/agents/tt-reviewer.md`
- `.claude/agents/tt-qa-runner.md`
- `.kiro/steering/claude-collaboration.md`

Modified:
- `CLAUDE.md`: appended section "Collaboration with Kiro" (pointer + `@.collaboration/HANDOFF_PROTOCOL.md` import).
- `.kiro/steering/temantumbuh.md`: `backend/seeds/` → `backend/internal/seed/`; `(OpenAPI contract)` → `(API contract, api.md)`.

Deleted: none.

## Branch / commits
Not applicable (no Git).

## How to verify
1. Read the files above.
2. Restart Claude Code in this folder and run `/agents`; expect `tt-reviewer` and `tt-qa-runner`.
3. In Kiro, open a new chat with `temantumbuh-architect` and ask: "Which file defines the Claude Code collaboration protocol, and what is the status of TT-000?" Expect it to cite `.collaboration/HANDOFF_PROTOCOL.md` and `IN_REVIEW`.

## Verified (commands actually run and results)
Run 2026-11-14 with a Node script (js-yaml from `web/node_modules`), outside the repo:
- Frontmatter parses for both subagents (`name`, `description`, `tools`, `model`; `name` = filename) and the new steering file (`inclusion`). Pass.
- 208 path references checked in new/edited files. All exist except intentional mentions of things that do not exist (`DECISIONS.md`, `SHARED_CONTEXT.md`, `reports/`, `backend/seeds/`, `docs/qa/acceptance/`, `docs/qa/bugs/`), `TT-NNN` placeholders, and pre-existing module-relative names in `CLAUDE.md`.
- Agent matrix vs disk: 8 Kiro agents and 2 Claude agents, all listed, none invented. Pass.
- Secret-pattern scan (Midtrans keys, Google API keys, private keys, JWT secrets, passwords): no matches. Pass.
- `find backend/internal backend/cmd backend/migrations web/src android/app/src e2e -mmin -180`: no files. No application code changed.

## Not verified / limitations
Kiro loading of the new steering file and its `#[[file:...]]` include; `/agents` listing in Claude Code.

## Open issues
- `docs/qa/acceptance/` and `docs/qa/bugs/` (named in `temantumbuh-qa.md`) do not exist yet.
- `docs/architecture/architecture.md` still describes a `modules/<name>` layout (owner: temantumbuh-architect).
- No root `.env.example`, although the ownership table lists it.

## Needs from other agents
`temantumbuh-architect` (optional): decide whether this setup also gets an ADR.

## Next action
Human reviews and runs the two manual checks. If both pass, set TT-000 to `DONE` in the task file and `.collaboration/TASK_BOARD.md`.
