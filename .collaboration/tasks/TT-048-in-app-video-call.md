# TT-048: In-app Video Call consultations (LiveKit)

- **Status:** IN_PROGRESS
- **Assigned:** main session (tt-backend, tt-android, tt-web rules)
- **Created:** 2026-12-10

## Objective
Consultations have two kinds, Chat and Video Call (VC), and both happen only inside TemanTumbuh. VC bookings get a real in-app video call that only the booking's Parent (Android) and Teacher (web) can open, while their consultation session is ACTIVE.

## Scope
- In: backend LiveKit integration (token endpoint, room create/delete, cleanup worker, config, health/integrations), API contract, Android VC screen, web Teacher VC panel, local LiveKit dev server, ADR 0025.
- Out: recording, screen sharing, group calls, production hosting choice (LiveKit Cloud vs self-host).

## Decision (human, 2026-12-10)
"kan konsul ada 2 jenis, vc sama chat ... lek misal chat, chatnya itu langsung di dalam app, dan kalo vc juga sama, link e dibuat bisa diakses dalem app tok." Provider chosen in the question dialog: **LiveKit (Recommended)**, including the new packages and a local LiveKit server binary. Recorded in [ADR 0025](../../docs/adr/0025-in-app-video-call-livekit.md).

## Files allowed to modify
- Backend: `backend/internal/video/` (new), `backend/internal/config/config.go`, `backend/internal/app/{server.go,catalog.go,workers.go,consultation_sessions.go,consultation_video.go,consultation_video_test.go}`, `backend/.env.example`, `docs/api/api.md`.
- Android: `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`, consultation screens and API/data files, strings.
- Web: `web/package.json`, `web/package-lock.json`, `web/src/app/teacher/consultations/[id]/session/**`, `web/src/lib/api/**`, CSP config if needed.
- Docs: `docs/adr/0025-*.md`, `docs/setup/`, this task, board.

## Files NOT allowed to modify
Migrations (no schema change needed: `consultation_services.channel` exists since 0006), payments, auth rules.

## Acceptance criteria
- [ ] `POST /consultation-sessions/{id}/video` returns `{url, room, token, expires_at}` only to the booking's Parent/Teacher, only for an ACTIVE session of a VIDEO_CALL/BOTH booking; CHAT booking 409 `VIDEO_NOT_AVAILABLE`; ended 409 `SESSION_ENDED`; not configured 503 `VIDEO_NOT_CONFIGURED`.
- [ ] Room per session, created by the backend; the LiveKit server does not auto-create rooms; room deleted when the session ends (explicit end, lazy expiry, cleanup worker).
- [ ] No LiveKit secret in code, logs or responses; config from env only; health/integrations report it.
- [ ] Android: VC booking shows a video call inside the session screen (camera + mic permission asked in context), chat stays available; leaving the screen ends the session (ADR 0019).
- [ ] Web Teacher: VC panel in the session page.
- [ ] Backend tests, web typecheck/tests, Android unit tests pass; a real call checked between phone and web.

## Test requirements
`go vet ./...`, `go test ./internal/app -run 'Session|Video' -count=1`, web `npm run typecheck` + `npm test`, Android `testDebugUnitTest assembleDebug`.

## Review required
Yes (API contract, auth/authorization of a new endpoint, new dependency).

## Work log
- 2026-12-10, main session (tt-backend rules): new `internal/video/livekit.go` (HS256 LiveKit JWT with the existing golang-jwt, Twirp RoomService over HTTP: CreateRoom/DeleteRoom/ListRooms; secret never logged or in errors). Config `LIVEKIT_URL`, `LIVEKIT_API_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET` (all-or-none, secret ≥32, wss in production), `.env.example`. New `internal/app/consultation_video.go`: `POST /consultation-sessions/{id}/video`, room `tt-<session>`, TTL min(10 min, closes_at), presence; `closeVideoRooms` after commit via an ended-session collector in `endSessionTx` (explicit end, lazy expiry in sessionTx/start/bookingSessions); worker `video-rooms` every 30 s. `/health/ready` and `/admin/integrations` report `video`. `docs/api/api.md` updated (also documents the existing `Service.channel` and availability `channel`/`specific_date`).
  - `go vet` OK. `go test ./internal/app -run 'Video|Session|Integration|Ready'`: pass (3 new tests: not configured, token rules incl. foreign/admin 404, CHAT 409, BOTH ok, LiveKit down 503, room closed on end; lazy expiry and worker). Full `go test ./...`: one failure `TestTokenVersionBumpsRevokeRefreshTokens` (expects 3 token_version bumps, finds 5 in `users.go`, `auth_reset.go`, `admin.go`, `seed/seed.go`): **pre-existing**, those files are unchanged since the last commit; needs tt-backend re-audit (R-01), not touched here.
  - Real LiveKit check: `livekit-server` v1.14.0 built from the official module source (`.tools/livekit/`, GitHub release asset download was reset by the network). Opt-in test `internal/video/livekit_live_test.go` against a temporary server (127.0.0.1:7890, auto_create false): create/list/delete OK, deleted room refused (`404 requested room does not exist`), wrong secret refused. Temporary server stopped.
- Android (tt-android rules): `livekit-android` 2.32.0 (+ JitPack limited to `com.github.davidliu`), RECORD_AUDIO/MODIFY_AUDIO_SETTINGS, `ConsultationVideo` model (toString hides token), API + repository, `ui/consultation/VideoCall.kt` (permissions asked on tap, TextureViewRenderer, mic/camera/hang up; closes on dispose), panel inside the ACTIVE session screen for VIDEO_CALL/BOTH; 17 strings ID/EN; `VideoCallTT048Test` (3). `testDebugUnitTest assembleDebug`: 462 tests, 0 failures. Debug APK grew to ~139 MB (WebRTC native libs, all ABIs). **Not installed on the phone yet** (adb: no device at the end of the session).
- Web (tt-web rules): `livekit-client` 2.26.3 (exact), `ConsultationVideo` type, `teacherApi.video`, `components/teacher/video-call.tsx` (dynamic import, no link, unmount disconnects) inside the ACTIVE chat card for video bookings, `video` icon, texts. typecheck OK, lint OK, vitest 28 files / 231 tests pass (2 timeouts seen once in a parallel run, passed on rerun and in isolation).
- Dev server: `docs/setup/scripts/app-server.ps1` starts LiveKit when `.tools/livekit/livekit-server.exe` exists (`-NoVideo` to skip): config `.tools/app-server/livekit.yaml` with node_ip = LAN IP, auto_create false; secret generated once in `.tools/app-server/livekit.secret` (gitignored, never printed); optional firewall rule "TemanTumbuh video call" (TCP 7880/7881, UDP 50000-50100, Private). Parsed OK; **not run** (the running app server on :8090 was not restarted: needs the human). `app-server.sh` (macOS) not updated yet.
- **Not verified:** a real call phone ↔ web (needs the app server restarted with video, phone installed, both on the same Wi-Fi).

## Escalation
