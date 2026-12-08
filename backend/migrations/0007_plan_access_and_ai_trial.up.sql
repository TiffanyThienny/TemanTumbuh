-- TT-040 (ADR 0024): three monthly plans. Each plan says what it opens: MATERIALS (subscription
-- materials), AI (the interactive camera and drawing features) or ALL. Existing plans keep MATERIALS.
ALTER TABLE subscription_plans
    ADD COLUMN IF NOT EXISTS access text NOT NULL DEFAULT 'MATERIALS'
        CHECK (access IN ('MATERIALS', 'AI', 'ALL'));

-- One free 3-day trial of the AI features per Parent account; NULL = not started yet.
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS ai_trial_ends_at timestamptz NULL;
