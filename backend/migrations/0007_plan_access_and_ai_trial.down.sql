ALTER TABLE users
    DROP COLUMN IF EXISTS ai_trial_ends_at;

ALTER TABLE subscription_plans
    DROP COLUMN IF EXISTS access;
