ALTER TABLE consultation_services
    ADD COLUMN IF NOT EXISTS channel text NOT NULL DEFAULT 'CHAT'
        CHECK (channel IN ('CHAT', 'VIDEO_CALL', 'BOTH'));

UPDATE consultation_services
SET channel = 'VIDEO_CALL'
WHERE title ILIKE '%Video Call%' OR title ILIKE '%(VC)%';

ALTER TABLE teacher_availability
    ADD COLUMN IF NOT EXISTS specific_date date NULL,
    ADD COLUMN IF NOT EXISTS channel text NOT NULL DEFAULT 'BOTH'
        CHECK (channel IN ('CHAT', 'VIDEO_CALL', 'BOTH'));

CREATE INDEX IF NOT EXISTS idx_teacher_availability_teacher_date
    ON teacher_availability (teacher_id, specific_date);
