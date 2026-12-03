# ADR 0019: Consultations happen only inside the app (in-app chat sessions)

Status: accepted (2026-12-01, human approval in TT-031: "Bangun chat in-app dulu").

## Context
- Before this ADR, a consultation was a booking plus a payment. On accepting, the Teacher entered a `meeting_url` (any https link: Zoom, Meet, wa.me), and the Parent app opened it in another app. Nothing about the session itself ran inside TemanTumbuh, and the backend had no session concept.
- The human requires consultations to be in-app only:
  - no WhatsApp, browser, external link or third-party app;
  - a session is active only while the user is inside the app;
  - it ends when the app goes to the background or is closed, and it is never reconnected automatically;
  - the rule is enforced by the backend, not only by the UI.

## Decision
- **Channel.** Consultations use an in-app **text chat session**: the Parent in the Android app, the Teacher in the web app. Audio and video are not available; adding them later needs its own decision (provider, cost, keys) and must follow the same rules.
- **External links removed.**
  - The API never returns `meeting_url`: the key is dropped from every Booking response, for Parent, Teacher and Admin (TT-031 implementation; first planned as "always `null`").
  - Teachers can no longer set it: `meeting_url` is no longer required on accept, and it is refused if sent.
  - The column stays, so no destructive migration is needed, and old values are not shown.
  - The Android app never opens an external link for a consultation.
- **Session rules (backend-enforced):**
  - A session belongs to one booking. It can start only when the booking is `CONFIRMED` and now is within `[start_at − 10 min, end_at]`. At most one `ACTIVE` session exists per booking.
  - Either participant (the booking's Parent or Teacher) can start it; the other joins the same active session.
  - Participants send heartbeats. A session is **ended** when any of these happens:
    - a participant ends it (leaving the app or the page, Back, logout);
    - a joined participant's last heartbeat is older than 30 s;
    - `end_at` passes.
  - Expiry is evaluated on every request touching the session, so it works without background workers.
  - An ended session never becomes active again. Continuing needs a **new** session, explicitly started by the user, within the same booking window. Clients never resume a session automatically.
  - Only participants can read a session and its messages. Only participants of an `ACTIVE` session can send messages.
  - Past transcripts stay readable inside the app for the participants.
- **Data placement.** Sessions and messages are business data of the booking and live in PostgreSQL (new migration). They are never cached in Redis.
- **Clients:**
  - **Android:**
    - Leaving the app ends the session: going to the background (Home, app switch, screen lock) and leaving the chat screen (Back) are detected with the process lifecycle.
    - If the process is killed, the heartbeat stops and the server ends the session.
    - The session id is never persisted, so it cannot be restored.
  - **Web:** a hidden page (`visibilitychange`) or leaving the page ends the session.

## Consequences
- New migration `0003_consultation_sessions` and new endpoints, plus a changed accept contract for Teachers (`docs/api/api.md`). Web (Teacher) and Android (Parent) change together.
- The migration reaches `temantumbuh_demo` only after the human's approval, as for 0002 (ADR 0018). The primary database stays unmigrated.
- Consultations whose Teacher already shared a meeting link outside the app cannot be policed by TemanTumbuh. The app no longer shows or opens those links.
