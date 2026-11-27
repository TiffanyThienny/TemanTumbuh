# TT-000: Claude Code ↔ Kiro collaboration setup

- **Status:** CANCELLED (superseded by [TT-001](TT-001-claude-only-migration.md))
- **Assigned:** Claude Code / main session
- **Created:** 2026-11-14 by Claude Code / main session

## Objective
Let Claude Code and Kiro work in this repo without conflicting edits, using shared files only.

## Scope
In: `.collaboration/` protocol, board, matrix, templates; two Claude Code subagents; a pointer in `CLAUDE.md`; a Kiro steering pointer; fixing wrong rows in the ownership table.
Out: application code, Kiro agent files, Git, MCP, hooks, real AI.

## Files allowed to modify
- `.collaboration/**` (new)
- `.claude/agents/tt-reviewer.md`, `.claude/agents/tt-qa-runner.md` (new)
- `.kiro/steering/claude-collaboration.md` (new)
- `CLAUDE.md` (append pointer only)
- `.kiro/steering/temantumbuh.md` (ownership-table rows that are wrong)

## Files NOT allowed to modify
`backend/`, `web/`, `android/`, `e2e/`, `.kiro/agents/`, `.kiro/steering/temantumbuh-collaboration.md`, `docs/` (all of it).

## Dependencies
Human approval of the Stage B design (received 2026-11-14 with decisions D1–D5).

## Expected output
Files listed above, a handoff to the human, and a verification report in chat.

## Acceptance criteria
- [x] Both subagent files have `name` and `description` frontmatter.
- [x] Every path referenced in new or edited files exists.
- [x] `.collaboration/AGENT_MATRIX.md` lists exactly the 8 files in `.kiro/agents/` and 2 in `.claude/agents/`.
- [x] No secrets in new or edited files.
- [x] No application code changed.
- [ ] Human has read the changed files.
- [ ] Kiro loads `.kiro/steering/claude-collaboration.md` and resolves the `#[[file:...]]` reference (manual test in Kiro).
- [ ] Claude Code lists `tt-reviewer` and `tt-qa-runner` in `/agents` after a restart (manual check).

## Test requirements
File and link checks (scripted, see the handoff). Kiro-side and `/agents` checks are manual.

## Known risks
- No Git: the done rule relies on handoffs listing every changed file.
- The Kiro `#[[file:...]]` include has not been observed working in this repo.
- Two environments could pick the same next ID if the human starts tasks in both at once; start new tasks in one environment at a time.

## Decisions (approved by the human, 2026-11-14)
- D1: No Git now; Git workflow documented as not active (protocol section 11).
- D2: AI stays simulation-only. Real on-device AI = separate future task, needs human approval + a new ADR in `docs/adr/`.
- D3: Claude Code coordinates across environments and reviews; `temantumbuh-architect` keeps architecture, ADRs and `docs/checklist.md`.
- D4: Exactly two Claude Code subagents; the eight Kiro agents are reused unchanged.
- D5: Decisions stay in `docs/adr/`, QA in `docs/qa/`, reviews in `docs/reviews/`. So the proposed `DECISIONS.md`, `README.md`, `SHARED_CONTEXT.md` and `reports/` were not created; templates live in `.collaboration/tasks/` and `.collaboration/handoffs/`.

No ADR was written: `docs/adr/` belongs to `temantumbuh-architect`. If the architect wants this recorded as an ADR, that is a follow-up task for Kiro.

## Handoff notes
- [TT-000-01 Claude Code → human](../handoffs/TT-000-01-claude-to-human.md)

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-14 | Claude Code / main session | Created, implemented, verified file checks; set IN_REVIEW |
| 2026-11-14 | Claude Code / main session | CANCELLED. Superseded by TT-001: Kiro is no longer used, so the Kiro acceptance criterion cannot apply; the artifacts were migrated to a Claude Code-only workflow by TT-001. The text above is kept unchanged as history. |
