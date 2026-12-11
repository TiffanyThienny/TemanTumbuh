# ADR 0025: In-app Video Call consultations with LiveKit

Status: accepted (2026-12-10, human approval in TT-048: Chat and VC both only inside the app; provider "LiveKit (Recommended)").

Amends [ADR 0019](0019-in-app-only-consultation-sessions.md), which kept audio and video out until a provider was chosen.

## Context
- A consultation service has a channel: `CHAT`, `VIDEO_CALL` or `BOTH` (`consultation_services.channel`, migration 0006). Until now every booking, VC included, only got the in-app text chat session.
- The human requires both kinds to happen only inside TemanTumbuh. A VC link must not be usable outside the app. The T&C forbid moving sessions, contacts or payments outside the app.

## Decision
- **Provider.** LiveKit (open-source WebRTC SFU). Development runs a local `livekit-server`; production may use LiveKit Cloud or a self-hosted server. This is configuration only: `LIVEKIT_URL` (what clients connect to), optional `LIVEKIT_API_URL` (server-side HTTP base), `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`. Without them the video endpoint returns 503 `VIDEO_NOT_CONFIGURED`, and `/health/ready` and `/admin/integrations` report it.
- **Video belongs to a session.** A video call is a part of the ADR 0019 consultation session, with the same rules: it exists only while the session is `ACTIVE`; leaving the app or the page ends the session; nothing reconnects automatically.
- **No shareable link.** The backend never returns a meeting URL. `POST /consultation-sessions/{id}/video` returns a short-lived LiveKit access token (10 minutes, never later than `closes_at`) for one room, issued only to the booking's Parent or Teacher, only for an `ACTIVE` session of a `VIDEO_CALL` or `BOTH` booking. A participant identity is fixed by the backend (`parent-<id>`, `teacher-<id>`).
- **Rooms.**
  - One room per session: `tt-<session id>`. An ended session's room is never reused.
  - Only the backend creates rooms, at most 2 participants. The LiveKit server runs with `room.auto_create: false`, so an old token cannot recreate a deleted room.
  - The backend deletes the room when the session ends: on an explicit end, on a lazy expiry during any request, and in a cleanup worker (every 30 s) that also applies the expiry rules to sessions whose room still exists.
- **Clients.** Android uses the LiveKit Android SDK inside the session screen; the Teacher web page uses `livekit-client`. The room token reaches the browser: it is a scoped, short-lived media token, not an account token, so the BFF rule "browser code never sees auth tokens" still holds.
- **Privacy.** No recording. Media is not stored by TemanTumbuh. Camera and microphone are asked for in context, only when the call starts.

## Consequences
- New dependencies: LiveKit Android SDK, `livekit-client` (web). The backend signs LiveKit JWTs with the existing `golang-jwt` and calls the LiveKit Twirp API over HTTP, so there is no new Go dependency.
- A secret (`LIVEKIT_API_SECRET`) is added to the backend configuration; it stays in environment variables and is never logged.
- Real video needs network reachability between the phone, the browser and the LiveKit server (WebRTC UDP, TCP fallback); local setup is documented in `docs/setup/`.
