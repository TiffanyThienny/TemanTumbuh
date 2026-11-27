# Agents and file ownership

This is the single source for file ownership. Workflow rules: `.collaboration/HANDOFF_PROTOCOL.md`.

## Ownership

Each path has exactly one owner. When the main session edits a subagent's path itself, it does so under a task claim and follows that subagent's definition file.

| Path | Owner |
|---|---|
| `backend/` (including `migrations/`, `internal/seed/`, `cmd/`), `docs/api/`, `docs/database/` | `tt-backend` |
| `android/` (including contract fixtures in `android/app/src/test/resources/contract/`) | `tt-android` |
| `web/` | `tt-web` |
| `docs/qa/` (new reports; existing files are history) | `tt-qa-runner` |
| `docs/reviews/` (new reviews; existing files are history) | `tt-reviewer` |
| `docs/architecture/`, `docs/adr/`, `docs/checklist.md`, `docs/design/`, `docs/setup/`, `e2e/`, `.collaboration/`, `.claude/`, `CLAUDE.md`, root files (`README.md`, `docker-compose.yml`, `.gitignore`), `.tools/gw.ps1` | main session |
| `.kiro/` | legacy archive, nobody edits |

## Agents

| Agent | Definition | Use for | Writes |
|---|---|---|---|
| Main session | `CLAUDE.md` + this folder | Coordination, integration, architecture, ADRs (after approval), `docs/checklist.md`, design system, acceptance criteria, final verification | Its paths above, task files, board |
| `tt-backend` | `.claude/agents/tt-backend.md` | Go/Gin API, PostgreSQL schema and migrations, seeds, MongoDB learning store, Redis, Midtrans, FCM, API contract | Claimed files in its paths |
| `tt-android` | `.claude/agents/tt-android.md` | Kotlin/Compose Parent app, contract fixtures | Claimed files in `android/` |
| `tt-web` | `.claude/agents/tt-web.md` | Next.js Teacher and Admin web | Claimed files in `web/` |
| `tt-qa-runner` | `.claude/agents/tt-qa-runner.md` | Running tests independently and reporting actual results; never fixes | One new file in `docs/qa/` |
| `tt-reviewer` | `.claude/agents/tt-reviewer.md` | Independent code, security, contract and UI/accessibility review; never fixes | One new file in `docs/reviews/` |

Implementers write the tests for their own module. `tt-qa-runner` and `tt-reviewer` stay independent from implementation.

## Legacy owner labels

Docs written before 2026-11-14 name owners with Kiro labels. Read them as:

| Label in docs | Now |
|---|---|
| `temantumbuh-backend`, `temantumbuh-database` | `tt-backend` |
| `temantumbuh-android` | `tt-android` |
| `temantumbuh-web` | `tt-web` |
| `temantumbuh-qa` | `tt-qa-runner` |
| `temantumbuh-reviewer` | `tt-reviewer` |
| `temantumbuh-architect`, `temantumbuh-uiux` | main session |

## Future option

If database work grows (many schema changes, data migrations, performance work), consider splitting a dedicated database subagent out of `tt-backend`. That needs the human's approval and an update to this file.
