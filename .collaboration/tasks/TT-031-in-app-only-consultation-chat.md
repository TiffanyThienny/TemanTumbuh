# TT-031: In-app only consultations (chat sessions)

- **Status:** IN_PROGRESS
- **Assigned:** main session / `tt-backend`, `tt-web`, `tt-android`, `tt-reviewer`
- **Created:** 2026-12-01

## Objective
Consultations happen only inside TemanTumbuh. They run as an in-app text chat session that is active only while the user is in the app, ends when the user leaves, is never reconnected automatically, and is enforced by the backend ([ADR 0019](../../docs/adr/0019-in-app-only-consultation-sessions.md)).

## Audit (2026-12-01, main session, read-only)
- **Backend:** a consultation is a booking (`consultation_bookings`) plus a payment. `POST /teacher/bookings/{id}/accept` requires `meeting_url` (any https URL, `consultations.go:773-794`), and `PATCH /teacher/bookings/{id}` can change it (`:899-912`). `meeting_url` is returned in the booking DTO (`:403`). No session, chat, audio or video exists.
- **Android:** "Buka tautan" opens `meeting_url` in another app with `Intent.ACTION_VIEW` (`ui/consultation/ConsultationScreens.kt:1258`, `:1444`). No in-app session exists.
- **Web (Teacher):** `components/teacher/booking-drawer.tsx` collects `meeting_url` on accept and edit (`lib/api/teacher.ts`, `lib/validation/forms.ts`, `lib/api/types.ts`).
- **Against the rules:**
  - rule 1 (no external link): violated;
  - rules 2–6 (in-app session, end on background, no reconnect, new session, all types): not possible without a session concept;
  - rule 7 (backend enforcement): nothing exists to enforce;
  - rule 8 (lifecycle): no session to manage.
  - Nothing complied, except that booking and payment are already backend-validated.

## Decisions (human, 2026-12-01)
- **"Bangun chat in-app dulu".** Text chat now; audio and video later, under a separate decision.
- **Approved for this task:**
  - a schema change through migration `0003_consultation_sessions`;
  - new endpoints;
  - the accept contract change (`meeting_url` removed);
  - Parent responses never contain `meeting_url`.
- **Approved (human, 2026-12-01, later the same day):** apply 0003 to `temantumbuh_demo` only.
  - Before: a `pg_dump` backup.
  - When: after the B review and its important fixes.
  - The demo API restart: if the human is running it, the human stops it (Ctrl+C) and restarts it with `-MidtransSandbox`.

## Contract (implemented by `tt-backend`; `docs/api/api.md` is the source after B)
- **Types:**
  - `ConsultationSession { id, booking_id, status: "ACTIVE"|"ENDED", started_by: "PARENT"|"TEACHER", started_at, ended_at|null, end_reason|null, parent_joined_at|null, teacher_joined_at|null, closes_at }`. `closes_at` is the booking `end_at`.
  - `end_reason` is one of `LEFT_APP`, `ENDED_BY_PARENT`, `ENDED_BY_TEACHER`, `HEARTBEAT_TIMEOUT`, `BOOKING_ENDED`.
  - `ConsultationMessage { id, session_id, seq, sender_role: "PARENT"|"TEACHER", body, created_at }`. `seq` is a monotonic bigint per database, used as the polling cursor.
- **Start or join:**
  - Parent: `POST /bookings/{id}/sessions`. Teacher: `POST /teacher/bookings/{id}/sessions`.
  - Returns 201 with a new session, or 200 with the existing `ACTIVE` one (the caller joins it).
  - The booking must be the caller's own (404 otherwise) and `CONFIRMED` (409 `BOOKING_NOT_CONFIRMED`).
  - Now must be within `[start_at − 10 min, end_at]` (409 `SESSION_WINDOW_CLOSED`).
- **History:** `GET /bookings/{id}/sessions` (Parent) and `GET /teacher/bookings/{id}/sessions` (Teacher) return the sessions of that booking, newest first.
- **Shared, participants only** (the booking's Parent or Teacher; anyone else gets 404):
  - `GET /consultation-sessions/{id}` → session.
  - `POST /consultation-sessions/{id}/heartbeat` → session; 409 `SESSION_ENDED` if ended. The first heartbeat or start from a role sets its `*_joined_at`.
  - `POST /consultation-sessions/{id}/end {reason: "LEFT_APP"|"USER_ENDED"}` → session. Idempotent: ending an ended session returns it unchanged. `USER_ENDED` maps to `ENDED_BY_PARENT` or `ENDED_BY_TEACHER` by role.
  - `GET /consultation-sessions/{id}/messages?after_seq=&limit=` (limit 1–200, default 100) → messages in ascending `seq` order. Readable after the end.
  - `POST /consultation-sessions/{id}/messages {body}` → 201 message. `body` is trimmed, 1–2000 characters. 409 `SESSION_ENDED` if the session is not active.
- **Expiry,** evaluated in every request touching a session, inside the transaction with the session row locked: if `now > closes_at`, the session ends with `BOOKING_ENDED`; if a joined role's last heartbeat is older than 30 s, it ends with `HEARTBEAT_TIMEOUT`. The status is persisted as `ENDED`, and an ended session never reopens.
- **`meeting_url`:**
  - Removed from `POST /teacher/bookings/{id}/accept` (no body field; sending it gives 422) and from `PATCH /teacher/bookings/{id}` (only `teacher_notes`).
  - Always `null` in every Parent response, and no longer returned to Teachers either.
  - The column stays.
- **Clients:**
  - heartbeat every 10 s while the chat is open;
  - message polling every 2–3 s while active;
  - never persist or auto-resume a session id;
  - after an end, show "Sesi berakhir" and offer "Mulai sesi baru", which is an explicit start.

## Slices
- **B `tt-backend`:**
  - migration `0003_consultation_sessions` (tables `consultation_sessions`, `consultation_messages`; a partial unique index for one ACTIVE session per booking);
  - handlers and tests;
  - the `meeting_url` removal;
  - `api.md`, `erd.md`, `data-placement.md`.
- **W `tt-web`** (parallel with B, coded against the contract above): the Teacher booking drawer without `meeting_url`; a chat panel or page for a booking (start or join, heartbeat, polling, end on `visibilitychange` hidden / `pagehide`, no auto-resume); tests.
- **A `tt-android`** (after the TT-030 fixes finish): remove the external-link buttons; a chat screen; process-lifecycle end; Back ends with a confirmation; strings in id and en; tests.
- **R `tt-reviewer`:** mandatory.

## Files allowed to modify
- **B:**
  - `backend/migrations/0003_consultation_sessions.{up,down}.sql` (new);
  - `backend/internal/app/consultation_sessions.go` and `_test.go` (new);
  - `backend/internal/app/consultations.go` (`meeting_url` only) and the existing tests that assert `meeting_url`;
  - `backend/internal/app/server.go` (routes);
  - `docs/api/api.md`, `docs/database/erd.md`, `docs/database/data-placement.md`.
- **W:** `web/src/components/teacher/**`, `web/src/app/teacher/**`, `web/src/lib/api/teacher.ts`, `web/src/lib/api/types.ts`, `web/src/lib/validation/forms.ts`, and their tests.
- **A:** `android/app/src/{main,test}/**` consultation files, `res/values*/strings.xml`, `AppNavHost.kt`, `DeepLinks.kt`, `data/api/Apis.kt`, `domain/model/Models.kt`, a new consultation-session repository, and contract fixtures.
- **Main session:** this file, the board, ADR 0019, `docs/checklist.md`.

## Files NOT allowed to modify
Payment code, seeds, migrations 0001/0002, `.claude/`, `.kiro/`. No database other than the test harness. No service start, stop or restart.

## Acceptance criteria
- [ ] The backend refuses start, message and heartbeat outside the rules (not a participant, not CONFIRMED, outside the window, ended), with tests.
- [ ] Heartbeat timeout (30 s) and `closes_at` end the session server-side without workers; an ended session never reopens; one ACTIVE session per booking, even under parallel starts (tested).
- [ ] `meeting_url` is never returned and cannot be set; no client opens an external link for a consultation.
- [ ] Android: Home, app switch, screen lock and Back end the session; a killed process leads to a timeout; reopening the app shows "ended" and never reconnects; a new session needs an explicit tap.
- [ ] Web: a hidden or closed page ends the session; no auto-resume.
- [ ] Strings in id and en (Android); `go vet`, backend tests, web lint/typecheck/tests for the touched files, and Android `assembleDebug` all pass.

## Review required
Yes: schema, migration, API contract, authorization.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-01 | `tt-backend` B | Changed files:<ul><li>`0003_consultation_sessions.{up,down}.sql`;</li><li>`consultation_sessions.go` + test (7 integration tests);</li><li>`consultations.go` (`meeting_url` removed from the DTO, strict accept, PATCH `teacher_notes` only);</li><li>`server.go` (9 routes), `booking_test.go`;</li><li>`api.md`, `erd.md`, `data-placement.md`.</li></ul>Deviation from the task file: the `meeting_url` key is **dropped** from Booking JSON instead of being `null` (web point 7; Android decodes with a default). Extra end trigger: a booking that is no longer CONFIRMED or is outside the window gives `BOOKING_ENDED`. A start notification is sent. History is capped at 100. Seeds still write `meeting_url` placeholders into the column (the API never reads them). Reported: vet 0; targeted tests ok 120 s; full suite `-timeout 30m` exit 0 | Recorded. Reviewer launched for B+W. 0003 is not applied to the demo database (needs the human) |
| 2026-12-01 | `tt-reviewer` B+W | `docs/reviews/2026-12-01-TT-031-B-W.md`: approve with follow-ups. M1 (a participant who never joined can send without being subject to the timeout), L1–L9. Notes: chat transcripts are new personal data with no retention rule yet (account deletion, TT-007); Android must not linkify message text. Reported: vet 0; `-run 'Session|Booking'` ok; web typecheck/lint 0; 39 tests pass | M1, L1–L4 and L9 sent to `tt-backend`; L6 to `tt-web`. L8 fixed by the main session (ADR 0019 now says the key is dropped). L5 and L7 are follow-ups |
| 2026-12-01 | `tt-backend` B review fixes | Fixes:<ul><li>M1: a sent message counts as presence.</li><li>L1: `createOrJoinSessionTx` plus a fallback test; the specific unique-violation assert.</li><li>L2: the timeout test uses a fixed clock.</li><li>L3: the Teacher link becomes `/teacher/consultations/{id}/session`.</li><li>L4: a 10-minute quiet period per booking and recipient.</li><li>L9: the import comment.</li><li>L5 documented as a limitation in `api.md`; L7 left open (seed).</li></ul>Reported: vet 0; `-run 'Session|Booking'` ok (10 `TestSession*` pass); full suite `-timeout 30m` exit 0 | Recorded |
| 2026-12-01 | main session (approved deploy) | Migration 0003 on the demo database:<ul><li>The demo API on 8081 was already running, started by the human with `-MidtransSandbox`; `/health/ready` shows `midtrans: configured`. It was left running: its binary predates 0003, and adding the tables does not affect it.</li><li>Backup `.tools\backups\temantumbuh_demo-before-0003-20261201-150158.dump` (123940 bytes, exit 0).</li><li>`-plan`: MANAGED_PENDING, applied 0001 and 0002, pending 0003 (would refuse on HAS_DATA, as expected).</li><li>`seed migrate … -confirm-existing-data temantumbuh_demo` → `applied [0003_consultation_sessions]`, exit 0.</li></ul>The primary database was not touched | Output read directly. To use the TT-031 endpoints, the human restarts the demo API (current code) after the Android chat is built |
| 2026-12-02 | `tt-android` A (stopped twice by session ends, resumed) | Android chat:<ul><li>`meetingUrl` and the external-link buttons removed.</li><li>`ConsultationSessionApi` (7 endpoints), `ConsultationSessionRepository`.</li><li>`ConsultationChat.kt`: `ChatRules`, `LeaveAppObserver` (process `ON_STOP`), `LeaveScreenObserver`, ViewModel (polling 2.5 s, heartbeat 10 s, 409/404 → ended, Back confirmation, `onCleared` end, no auto-resume: only a boolean in `SavedStateHandle`).</li><li>`ConsultationChatScreen.kt`, route `bookings/{id}/chat`; 46 `chat_*` strings in id and en.</li><li>`lifecycle-process` in `build.gradle.kts`.</li><li>Booking fixtures without `meeting_url`; derived session fixtures.</li></ul>Non-demo audit: no Demo UI on real data, no faked success, no placeholders; the Home child switcher was enabled in non-demo mode. Reported: `assembleDebug compileDebugUnitTestKotlin` OK; 7 classes, 90 tests, 0 failures | APK 12-02 11:17 copied to `.tools\apk\app-debug-20261202-chat.apk` and installed on the phone (`adb reverse tcp:8081` set). Chat not yet tried against the API: the demo API running now was started by the human without `-MidtransSandbox` and on unknown code; restarting on the current code is the human's action. `tt-reviewer` for the Android chat is pending |
| 2026-12-02 | `tt-reviewer` A | `docs/reviews/2026-12-02-TT-031-Android.md`: approve with follow-ups. M1 (`LEFT_APP` text blames the Parent when the Teacher left), M2 (no transcripts for COMPLETED/NO_SHOW, against ADR 0019), L1–L10. Reported: `compileDebugKotlin` OK; the 2 chat test classes, 26 tests, pass | Sent to `tt-android`: M1, M2, L1–L4, L7, L8, L10, L5 (best effort). Main session decision L6: split-screen counts as in the app (no end). L9 open until real fixtures can be captured from a live API |
| 2026-12-02 | `tt-android` A review fixes | Fixes:<ul><li>M1: neutral `LEFT_APP` text unless this ViewModel ended the session (`leftHereIds`).</li><li>M2: `chatEntry` gives HISTORY for COMPLETED/NO_SHOW and statuses with sessions; "Riwayat chat" button.</li><li>L1: a start in flight is ended when the screen is popped.</li><li>L2: `EndedSessionMemory` (process memory only), retry the end, never offer join.</li><li>L3, L4 (focus heading), L5 (`announceForAccessibility`), L7 (Home error and retry), L8 (lazy transcript), L10 (`safeEnd`).</li><li>6 new string keys in id and en.</li></ul>Reported: `assembleDebug compileDebugUnitTestKotlin` OK; 5 classes, 79 tests, 0 failures | APK 12-02 11:41 copied to `.tools\apk\app-debug-20261202-chatfix.apk`. Not installed: the phone was disconnected (`adb devices` empty). The demo API is up but `midtrans: not_configured` |
| 2026-12-01 | `tt-web` W follow-up | L6: the live region is always rendered (empty) while active; new test; message-field queries by role. `consultation-chat.tsx` was re-wrapped with prettier (formatting only). Reported: typecheck 0, lint 0, `src/components/teacher src/app/teacher` 40/40 | The contract points were confirmed against `api.md`. The Teacher deep link in `api.md:296` is still the old one; `tt-backend` is changing it (L3) |
| 2026-12-01 | `tt-web` W | `meeting_url` removed (`types.ts`, `teacher.ts`, `forms.ts`, `booking-drawer.tsx` + test). New files: `consultation-session.ts` (controller: polling every 2.5 s, heartbeat every 10 s, `end`/`leave` with keepalive fetch through the BFF, id kept in memory only), `consultation-chat.tsx`, `consultation-history.tsx`, `consultation-session-links.ts`, `app/teacher/consultations/[id]/session/{page,layout}.tsx`. The title template in `consultations/layout.tsx` was changed. New tests: 12 + 8 + 1. Reported: typecheck 0, lint 0, full vitest 26 files 208 PASS | The 8 contract points the web needs were forwarded to `tt-backend` while B was still running. Not run against the real backend |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-01 | main session | Created from the human's request; read-only audit; decision "chat in-app dulu"; ADR 0019; IN_PROGRESS |
