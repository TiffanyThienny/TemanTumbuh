# ADR 0001: Monorepo, single Go service with background workers

Status: accepted (2026-10-22)

Context: three clients share one backend; the team is small and the environment has no container runtime.

Decision: one repository (`backend/`, `web/`, `android/`, `docs/`). One Go/Gin binary serves `/api/v1` and runs workers (outbox, holds, subscriptions, reconciliation, reminders, no-show release). Workers use `FOR UPDATE SKIP LOCKED` or idempotent updates so multiple replicas are safe. Migrations are embedded and applied at startup (*superseded in part by ADR 0015:* they stay embedded but are applied only by `seed migrate` after its safety gate; the API never migrates). Handlers and services live in `internal/app` per module file; infrastructure in `internal/platform`, `auth`, `notify`, `payment`, `simulation`, `learning`.

Consequences: simple deploys and atomic contract changes. If a module grows, it can be extracted behind the existing service functions. Rate limiting is in-memory per replica (documented limitation).
