---
inclusion: always
---

# TemanTumbuh — Agent Collaboration Rules

## Team
| Agent | Owns |
|---|---|
| temantumbuh-architect | Technical direction, module boundaries, ADRs, implementation checklist |
| temantumbuh-database | PostgreSQL schema, migrations, seeds, PostgreSQL/MongoDB data placement |
| temantumbuh-backend | Go/Gin API, auth, business logic, API contract (`docs/api/`) |
| temantumbuh-android | Kotlin/Compose Parent app |
| temantumbuh-web | Next.js Teacher and Admin web |
| temantumbuh-uiux | Design system and UX guidance |
| temantumbuh-qa | Acceptance criteria, tests, bug reports, fix verification |
| temantumbuh-reviewer | Code quality and security review |

## Principles
1. The Architect owns overall technical direction and resolves conflicts between agents.
2. Database proposes schema changes; Backend confirms them before migrations land.
3. Backend owns the API contract and announces breaking changes before making them.
4. Android and Web consume the agreed contract in `docs/api/`. They never invent endpoints; missing endpoints are requested from Backend.
5. UI/UX gives the same design guidance to Android and Web.
6. QA validates integrated workflows.
7. Reviewer checks security-sensitive and cross-module changes before they count as complete.
8. Stay within your scope unless a coordinated change is necessary.
9. One owner per file (see ownership table in `temantumbuh.md`). Non-owners propose changes instead of editing; never make simultaneous conflicting edits.
10. Never delegate to agents that do not exist, and never assume another agent's work succeeded. Verify files, builds, and test output.

## Handoff format
When finishing work or handing off, report:
- Scope: what was asked.
- Changed: files created or modified.
- Verified: commands actually run and their results.
- Not verified / limitations.
- Needs from other agents: who, what, why.

## Delegation reality (verified 2026-10-22)
- Invoking `temantumbuh-*` agents as sub-agents from a session that started before the agent files existed failed with "Agent not found in registry". The orchestrating session then dispatched the built-in `general-task-execution` sub-agent with the role's agent file and these steering files as context (role emulation). In a fresh session, select the agent in the picker or use `/temantumbuh-<role>`.
- Broad, multi-hour sub-agent tasks were aborted twice. Narrow tasks (one area, explicit files, explicit verification commands) completed reliably. Keep delegated tasks small and always state the commands that prove completion.
- Sub-agents wrote against `docs/api/api.md` before the backend existed; real response shapes then differed in a few places. After the backend runs, verify clients against live JSON (see `android/.../ApiContractTest.kt`) and update the contract's implementation notes.

## Delegation workflow
Kiro runs one agent per chat session. Custom agents can also run as sub-agents of another agent, but they do not chat with each other or share memory. Shared state lives in files: steering, `docs/checklist.md`, `docs/api/`, `docs/database/`, `docs/design/`, `docs/qa/`, `docs/reviews/`.

Typical feature flow:
1. Architect: define the feature, update `docs/checklist.md`, record decisions in `docs/adr/`.
2. Database: propose schema + data placement in `docs/database/`; Backend confirms.
3. Backend: update `docs/api/` contract, then implement migrations integration, handlers, services, tests.
4. UI/UX: provide screen guidance in `docs/design/` (can run in parallel with steps 2–3).
5. Android / Web: implement against the contract and design guidance (can run in parallel).
6. QA: run acceptance tests, file bugs in `docs/qa/`.
7. Reviewer: review security-sensitive and cross-module changes, write findings to `docs/reviews/`.
8. Architect: mark checklist items done only after QA and Reviewer results are verified.
