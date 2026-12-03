-- TT-030 / ADR 0007 + ADR 0018: child learning profiles owned by one Parent account.
-- A child is never a user: no login, credential, token or role. Only a nickname, the birth year
-- (never a full date of birth) and learning needs are stored; no photo.
-- "locked" (ADR 0018) is computed on every read from the subscription state and is never stored.

CREATE TABLE child_profiles (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    parent_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    nickname       text NOT NULL CHECK (char_length(btrim(nickname)) BETWEEN 1 AND 40),
    birth_year     integer NOT NULL CHECK (birth_year BETWEEN 2000 AND 2200),
    learning_needs text[] NOT NULL DEFAULT '{}'
                   CHECK (cardinality(learning_needs) <= 10 AND array_position(learning_needs, NULL) IS NULL),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now()
);

-- Listing (oldest first) and the "oldest profile stays usable" rule both read by parent and creation order.
CREATE INDEX child_profiles_parent_created_idx ON child_profiles (parent_id, created_at, id);
