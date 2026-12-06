DROP INDEX IF EXISTS idx_teacher_availability_teacher_date;

ALTER TABLE teacher_availability
    DROP COLUMN IF EXISTS channel,
    DROP COLUMN IF EXISTS specific_date;

ALTER TABLE consultation_services
    DROP COLUMN IF EXISTS channel;
