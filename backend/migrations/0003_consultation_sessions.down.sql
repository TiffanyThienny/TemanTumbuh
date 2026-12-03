-- Reverts 0003_consultation_sessions. This deletes every consultation chat transcript; export them first
-- if they must be kept. consultation_bookings (including the unused meeting_url column) is not touched.
DROP TABLE IF EXISTS consultation_messages;
DROP TABLE IF EXISTS consultation_sessions;
