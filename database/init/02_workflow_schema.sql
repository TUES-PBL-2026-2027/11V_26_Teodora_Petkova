-- Run after 01_core_schema.sql. Each proposal and its ordered changes form one aggregate.
BEGIN;

CREATE TABLE proposals (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    creation_date DATE NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE TABLE proposal_changes (
    proposal_id TEXT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    position INTEGER NOT NULL CHECK (position >= 0),
    original_lesson_id TEXT NOT NULL REFERENCES lessons(id) ON DELETE RESTRICT,
    original_date DATE NOT NULL,
    priority TEXT NOT NULL CHECK (priority IN ('REQUIRED', 'PREFERRED', 'OPTIONAL')),
    change_type TEXT NOT NULL CHECK (change_type IN ('CANCEL', 'MOVE', 'SUBSTITUTE')),
    destination_date DATE,
    destination_room_id TEXT REFERENCES rooms(id) ON DELETE RESTRICT,
    destination_start_period SMALLINT CHECK (destination_start_period BETWEEN 1 AND 8),
    -- Only substitute() takes a teacher argument. move() uses the original teacher.
    destination_teacher_id TEXT REFERENCES teachers(id) ON DELETE RESTRICT,

    PRIMARY KEY (proposal_id, position),
    UNIQUE (proposal_id, original_lesson_id, original_date),
    CONSTRAINT no_required_cancellation CHECK (change_type <> 'CANCEL' OR priority <> 'REQUIRED'),
    CONSTRAINT valid_destination CHECK (
        (change_type = 'CANCEL'
            AND destination_date IS NULL AND destination_room_id IS NULL
            AND destination_start_period IS NULL AND destination_teacher_id IS NULL)
        OR
        (change_type = 'MOVE'
            AND destination_date IS NOT NULL AND destination_room_id IS NOT NULL
            AND destination_start_period IS NOT NULL AND destination_teacher_id IS NULL)
        OR
        (change_type = 'SUBSTITUTE'
            AND destination_date IS NOT NULL AND destination_room_id IS NOT NULL
            AND destination_start_period IS NOT NULL AND destination_teacher_id IS NOT NULL)
    )
);

-- A row CHECK cannot read the weekly lesson or its periods. Check the Java
-- constructor/factory preconditions at write time, without simulating a timetable.
CREATE FUNCTION check_change_source() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    source_day SMALLINT;
    source_teacher TEXT;
    duration INTEGER;
    span INTEGER;
BEGIN
    SELECT day_of_week, teacher_id INTO source_day, source_teacher
    FROM lessons WHERE id = NEW.original_lesson_id;
    IF NOT FOUND THEN
        RETURN NEW; -- The foreign key reports a missing lesson.
    END IF;

    IF EXTRACT(ISODOW FROM NEW.original_date) <> source_day THEN
        RAISE EXCEPTION 'Original date does not match lesson %', NEW.original_lesson_id
            USING ERRCODE = '23514';
    END IF;
    IF NEW.change_type = 'SUBSTITUTE' AND NEW.destination_teacher_id = source_teacher THEN
        RAISE EXCEPTION 'Substitute must differ from the original teacher'
            USING ERRCODE = '23514';
    END IF;

    SELECT count(*), max(period_number) - min(period_number) + 1 INTO duration, span
    FROM lesson_periods WHERE lesson_id = NEW.original_lesson_id;
    IF duration = 0 OR duration <> span THEN
        RAISE EXCEPTION 'Lesson % requires a nonempty consecutive block', NEW.original_lesson_id
            USING ERRCODE = '23514';
    END IF;
    IF NEW.destination_start_period + duration - 1 > 8 THEN
        RAISE EXCEPTION 'Destination would end after period 8' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER validate_change_source
BEFORE INSERT OR UPDATE ON proposal_changes
FOR EACH ROW EXECUTE FUNCTION check_change_source();

CREATE TABLE notifications (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    proposal_id TEXT NOT NULL REFERENCES proposals(id) ON DELETE RESTRICT,
    student_id TEXT NOT NULL REFERENCES students(school_email) ON DELETE RESTRICT,
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    UNIQUE (proposal_id, student_id)
);

-- Queries by proposal ID use the leading columns of the composite keys above.
CREATE INDEX proposals_creation_date_idx ON proposals (creation_date);
CREATE INDEX proposals_status_idx ON proposals (status);
CREATE INDEX proposal_changes_occurrence_idx ON proposal_changes (original_lesson_id, original_date);
CREATE INDEX notifications_student_idx ON notifications (student_id);
CREATE INDEX notifications_status_idx ON notifications (status);

COMMIT;
