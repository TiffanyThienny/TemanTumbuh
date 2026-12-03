-- Reverts 0002_child_profiles. Learning sessions in MongoDB that carry a child_id keep it as a
-- dangling reference; delete them first if the profiles are being removed for privacy (ADR 0007 Q3).
DROP TABLE IF EXISTS child_profiles;
