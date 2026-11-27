# ADR 0013: Email availability check during registration

Status: accepted (2026-11-20, human decision 3 in TT-018). Implementation pending (TT-018 Phase 1).

## Context
- Registration is stepped (email first). The user must not continue with an email that is malformed or already registered.
- Today a taken email is only reported at the final submit (`409 EMAIL_TAKEN`, unique index `users_email_lower_uq`).
- Any availability check reveals whether an email has an account (email enumeration). The registration endpoint already reveals it through `EMAIL_TAKEN`.

## Decision
- New public endpoint `POST /api/v1/auth/email-availability` with body `{"email": "..."}`. The email is in the body, not the URL, so it does not end up in access logs or caches.
- The server trims and lower-cases the email and validates its format first (`422` field error `email`); then answers `200 {"available": true|false}`. The response never contains account data (role, status, name).
- A dedicated per-client rate limiter, stricter than registration (proposal: 1 request per 3 s, burst 5), returning the standard `429 RATE_LIMITED`.
- The email is not logged by this handler.
- The check is advisory. `POST /auth/register/*` keeps the unique index and `409 EMAIL_TAKEN` for races; the client returns the user to the email step in that case.
- No Redis caching of the answer.

## Reason
- The human requires the backend to be the authority for the check before the next step.
- The incremental enumeration risk over the existing `EMAIL_TAKEN` response is small; rate limiting bounds bulk probing.

## Consequences
- New public contract in `docs/api/api.md`.
- Rate limiter state is per replica (same as the existing limiters); a multi-replica deployment allows proportionally more probes.
- Constant-time responses are not attempted: the query is a single indexed lookup either way.
