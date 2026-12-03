-- TT-031 / ADR 0019: in-app consultation chat sessions. A session belongs to one consultation booking;
-- messages belong to one session. Both are booking business data in PostgreSQL (never cached in Redis).
-- The expiry rules (booking end, 30 s heartbeat timeout) are evaluated by the API inside the request
-- transaction with the session row locked; an ENDED session never becomes ACTIVE again.
-- consultation_bookings.meeting_url is kept (no destructive change) but is no longer written or returned.

CREATE TABLE consultation_sessions (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id           uuid NOT NULL REFERENCES consultation_bookings(id),
    status               text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','ENDED')),
    started_by           text NOT NULL CHECK (started_by IN ('PARENT','TEACHER')),
    started_at           timestamptz NOT NULL,
    closes_at            timestamptz NOT NULL,
    ended_at             timestamptz,
    end_reason           text CHECK (end_reason IN ('LEFT_APP','ENDED_BY_PARENT','ENDED_BY_TEACHER','HEARTBEAT_TIMEOUT','BOOKING_ENDED')),
    parent_joined_at     timestamptz,
    teacher_joined_at    timestamptz,
    parent_last_seen_at  timestamptz,
    teacher_last_seen_at timestamptz,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    -- ACTIVE has no end; ENDED always has both an end time and a reason.
    CHECK ((status = 'ACTIVE') = (ended_at IS NULL)),
    CHECK ((status = 'ACTIVE') = (end_reason IS NULL)),
    CHECK (ended_at IS NULL OR ended_at >= started_at),
    CHECK (closes_at >= started_at),
    -- A role is joined exactly when it has a last heartbeat.
    CHECK ((parent_joined_at IS NULL) = (parent_last_seen_at IS NULL)),
    CHECK ((teacher_joined_at IS NULL) = (teacher_last_seen_at IS NULL))
);

-- At most one ACTIVE session per booking (parallel starts resolve to one session).
CREATE UNIQUE INDEX consultation_sessions_one_active_idx ON consultation_sessions (booking_id) WHERE status = 'ACTIVE';
-- History per booking, newest first.
CREATE INDEX consultation_sessions_booking_idx ON consultation_sessions (booking_id, started_at DESC, id DESC);

CREATE TABLE consultation_messages (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id  uuid NOT NULL REFERENCES consultation_sessions(id) ON DELETE CASCADE,
    -- Monotonic per database; clients poll with ?after_seq=.
    seq         bigint GENERATED ALWAYS AS IDENTITY,
    sender_id   uuid NOT NULL REFERENCES users(id),
    sender_role text NOT NULL CHECK (sender_role IN ('PARENT','TEACHER')),
    -- Stored trimmed by the API; 1-2000 characters after trimming whitespace.
    body        text NOT NULL CHECK (char_length(body) <= 2000 AND char_length(btrim(body, E' \t\r\n')) >= 1),
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT consultation_messages_seq_key UNIQUE (seq)
);

-- Polling reads one session's messages in seq order after a cursor.
CREATE INDEX consultation_messages_session_seq_idx ON consultation_messages (session_id, seq);
