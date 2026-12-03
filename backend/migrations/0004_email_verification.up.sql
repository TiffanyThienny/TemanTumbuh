-- TT-034: email verification for Parent registration (approved by the human on 2026-12-02).
--
-- users.email_verified_at: NULL means the email address has not been verified. The column default is
-- now(), which backfills every existing user (all existing accounts keep logging in) and keeps the
-- seed commands (admin, reference, demo, demo-data), which insert users directly, producing verified
-- accounts without changing them. The API registration paths always write the column explicitly
-- (NULL for a new account); only an unverified PARENT is refused at login (403 EMAIL_NOT_VERIFIED).
ALTER TABLE users ADD COLUMN email_verified_at timestamptz DEFAULT now();

-- One pending verification code per user. The code itself is never stored: code_hash is an
-- HMAC-SHA256 (keyed from JWT_SECRET, bound to the user id) compared in constant time by the API.
-- attempts counts wrong codes for the current code (max 5); expires_at is 15 minutes after sending.
-- send_count/send_count_window_start enforce at most 5 sends per hour, last_sent_at the 60 s cooldown.
-- The row is deleted when the email is verified; it cascades with the user.
CREATE TABLE email_verifications (
    user_id                 uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    code_hash               bytea NOT NULL CHECK (octet_length(code_hash) = 32),
    expires_at              timestamptz NOT NULL,
    attempts                integer NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
    last_sent_at            timestamptz NOT NULL,
    send_count_window_start timestamptz NOT NULL,
    send_count              integer NOT NULL DEFAULT 1 CHECK (send_count BETWEEN 0 AND 5),
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now()
);
