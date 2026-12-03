-- Reverts 0004_email_verification. Pending verification codes are discarded, and accounts that were
-- never verified become indistinguishable from verified ones (they can log in again after the revert).
DROP TABLE IF EXISTS email_verifications;
ALTER TABLE users DROP COLUMN IF EXISTS email_verified_at;
