CREATE TABLE password_resets (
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
