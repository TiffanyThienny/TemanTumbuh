# Claude Code workflow protocol

This is the single source for how work is planned, delegated and verified in this repo. Claude Code is the only active development environment (since 2026-11-14). `.kiro/` is a legacy archive and is never used for live rules. Agents and file ownership: `.collaboration/AGENT_MATRIX.md`.

## 1. Roles

| Who | Does |
|---|---|
| Main session | Coordinator and integration owner: breaks tasks down, writes task files and acceptance criteria, picks subagents, integrates and verifies their work, updates the board. Also owns architecture and technical coordination, ADR authoring, `docs/checklist.md`, UI/UX direction and design-system decisions, and final verification |
| Subagents | Implement (`tt-backend`, `tt-android`, `tt-web`) or verify independently (`tt-qa-runner`, `tt-reviewer`). They start with a fresh context: they know only their definition file, `CLAUDE.md` and the prompt. They cannot call other subagents or talk to each other |
| Human | Approves new technical decisions (before an ADR is recorded), protected-contract changes, and anything this protocol escalates |

## 2. Where things live

| What | Location (only) |
|---|---|
| Tasks, task board, session handovers, agent matrix, this protocol | `.collaboration/` |
| Technical decisions | `docs/adr/` (written by the main session after human approval) |
| QA reports and bugs | `docs/qa/` |
| Code and security reviews | `docs/reviews/` |
| Feature status | `docs/checklist.md` |
| API contract | `docs/api/api.md` |
| Data model and placement | `docs/database/` |
| Design system | `docs/design/` |

## 3. Task lifecycle

- **ID:** `TT-NNN` (three digits). Next ID = highest ID in `.collaboration/TASK_BOARD.md` + 1. Create the board row, then `.collaboration/tasks/TT-NNN-short-name.md` from `.collaboration/tasks/_TEMPLATE.md`.
- **Status (fixed set):** `TODO` → `IN_PROGRESS` → `IN_REVIEW` → `DONE`, plus `BLOCKED` and `CANCELLED`.
- **Flow:**
  1. The main session receives the task and identifies the affected modules and owners (`.collaboration/AGENT_MATRIX.md`).
  2. It writes the task file (objective, allowed files, acceptance criteria, test commands) and the board row. This claims the files.
  3. It delegates to subagents (section 5), or makes a small change itself following the owning subagent's file.
  4. It integrates: reads every changed file the subagent reported and checks it against the task.
  5. `tt-qa-runner` runs the relevant tests and reports actual results.
  6. `tt-reviewer` reviews the actual code. This is **mandatory** when the task touches auth, authorization, payments, roles, entitlements, the database schema or migrations, or the API contract, and for UI changes (accessibility and design consistency).
  7. The main session checks every acceptance criterion against the files and the QA/review results, then sets `DONE`. It updates `docs/checklist.md` when a module's status changes.
- Update the task's change log and the board row's `Updated` date on every status change.

## 4. File claims

A task in `IN_PROGRESS` claims the files listed under "Files allowed to modify". No other task may edit them until that task is `IN_REVIEW`, `DONE` or `CANCELLED`. Subagents running in parallel must get disjoint file lists; never run two subagents that may edit the same file at the same time. Claim specific files or narrow directories, never the whole repo.

## 5. Delegation (main session ↔ subagent)

**The prompt to a subagent must contain:**
- Task ID and task file path.
- Objective, in one or two sentences.
- Exact files allowed to modify, and files not allowed.
- Acceptance criteria.
- The commands that prove completion.
- Relevant contract and doc paths, and decisions already made.

Keep each delegation narrow: one module, explicit files, explicit commands. Broad, multi-hour delegations have failed before.

**The subagent returns (handoff format):**
- **Scope:** what was asked.
- **Changed:** every file created, modified or deleted.
- **Verified:** commands actually run and their actual results.
- **Not verified / limitations.**
- **Open issues.**
- **Needs:** which owner, what, and why.

**The main session never assumes a subagent succeeded.** It reads the changed files, records the return as an entry in the task file's "Work log", and re-runs or delegates verification. If a task stops unfinished at the end of a session, the main session writes a session handover in `.collaboration/handoffs/TT-NNN-NN-session.md` from `.collaboration/handoffs/_TEMPLATE.md`.

## 6. Done rule

A task is `DONE` only after the main session has read the actual changed files and checked every acceptance criterion, with test commands actually run (by `tt-qa-runner` or the main session). "The subagent said it finished" is not enough. Without Git there is no diff, so every return must list every changed file.

## 7. Protected contracts

No subagent may change these on its own: database schemas and migrations, data placement (PostgreSQL vs MongoDB vs Redis), API request/response formats, auth rules, payment flow, user roles, business rules, shared design tokens (`docs/design/tokens.md`).

A change needs: (1) the proposal written in the task file, (2) the human's approval, (3) an ADR in `docs/adr/` when it is a technical decision, and (4) updates to every affected client in the same or a linked task (backend, web, Android, contract fixtures in `android/app/src/test/resources/contract/`). Migration and data-integrity rules: `.claude/agents/tt-backend.md`.

## 8. Cross-module changes

Split the work per owner with disjoint file claims. The contract changes first (`tt-backend` updates `docs/api/api.md` and the backend), then the clients (`tt-web`, `tt-android`). A missing endpoint reported by a client goes back to `tt-backend` through the main session.

## 9. Conflicts

If subagent results, docs and code, or two options disagree: stop, set the task to `BLOCKED`, write the options and trade-offs under "Escalation" in the task file, and ask the human. For "what exists", the code wins; record the doc mismatch in the task file instead of silently fixing it outside scope.

## 10. Product guardrails

Product, engineering and invariant rules, including the AI scope (Object Detection only, honestly labelled; simulated until a real model is approved), live only in `CLAUDE.md`.

## 11. Git workflow: future enhancement, NOT ACTIVE

The repo has no Git today. Do not run `git init` or any Git command that changes state. If the human later initializes Git:

- Branches: `claude/TT-NNN-short-name`.
- Commit messages: `TT-NNN: <summary>`.
- Returns then add the branch and commit hashes, and the done rule uses the real diff.
