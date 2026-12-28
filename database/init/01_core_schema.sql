-- ClassShift core domain. Apply once to an empty schema with ON_ERROR_STOP=1.
BEGIN;

-- EntityId uses letters and ASCII digits, separated by single hyphens or
-- underscores. All-zero IDs are invalid. Names need not be unique.
CREATE TABLE teachers (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    name TEXT NOT NULL CHECK (name ~ '[^[:space:]]')
);

CREATE TABLE subjects (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    name TEXT NOT NULL CHECK (name ~ '[^[:space:]]')
);

CREATE TABLE school_classes (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    name TEXT NOT NULL CHECK (name ~ '[^[:space:]]')
);

CREATE TABLE rooms (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    name TEXT NOT NULL CHECK (name ~ '[^[:space:]]')
);

-- Student identity is the case-sensitive school email. Java uses ASCII whitespace.
CREATE TABLE students (
    school_email TEXT PRIMARY KEY CHECK (school_email COLLATE "C" ~ '^[^[:space:]@]+@[^[:space:]@]+$'),
    school_class_id TEXT NOT NULL REFERENCES school_classes(id) ON DELETE RESTRICT
);

-- ISO weekday numbers match DayOfWeek.getValue(): Monday = 1, Sunday = 7.
-- Lesson accepts any weekday. Scheduling decisions remain in Java.
CREATE TABLE lessons (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    teacher_id TEXT NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
    subject_id TEXT NOT NULL REFERENCES subjects(id) ON DELETE RESTRICT,
    school_class_id TEXT NOT NULL REFERENCES school_classes(id) ON DELETE RESTRICT,
    room_id TEXT NOT NULL REFERENCES rooms(id) ON DELETE RESTRICT
);

-- Lesson validates a non-empty consecutive block. Absence validates a non-empty
-- set that may contain gaps. These cross-row rules require the future JDBC
-- repositories to save each validated parent and its periods in one transaction.
CREATE TABLE lesson_periods (
    lesson_id TEXT NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
    period_number SMALLINT NOT NULL CHECK (period_number BETWEEN 1 AND 8),
    PRIMARY KEY (lesson_id, period_number)
);

CREATE TABLE absences (
    id TEXT PRIMARY KEY CHECK (id ~ '^[[:alpha:]0-9]+([-_][[:alpha:]0-9]+)*$' AND id !~ '^0+$'),
    teacher_id TEXT NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
    absence_date DATE NOT NULL
);

CREATE TABLE absence_periods (
    absence_id TEXT NOT NULL REFERENCES absences(id) ON DELETE CASCADE,
    period_number SMALLINT NOT NULL CHECK (period_number BETWEEN 1 AND 8),
    PRIMARY KEY (absence_id, period_number)
);

-- No parent means unconfigured. A parent without periods explicitly marks a
-- non-working day. Otherwise only the listed periods are configured.
CREATE TABLE teacher_availability (
    teacher_id TEXT NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 5),
    PRIMARY KEY (teacher_id, day_of_week)
);

CREATE TABLE teacher_availability_periods (
    teacher_id TEXT NOT NULL,
    day_of_week SMALLINT NOT NULL,
    period_number SMALLINT NOT NULL CHECK (period_number BETWEEN 1 AND 8),
    PRIMARY KEY (teacher_id, day_of_week, period_number),
    FOREIGN KEY (teacher_id, day_of_week)
        REFERENCES teacher_availability(teacher_id, day_of_week) ON DELETE CASCADE
);

-- Composite primary keys already support lookups by their leading columns.
CREATE INDEX students_school_class_idx ON students (school_class_id);
CREATE INDEX lessons_day_of_week_idx ON lessons (day_of_week);
CREATE INDEX lessons_teacher_idx ON lessons (teacher_id);
CREATE INDEX lessons_subject_idx ON lessons (subject_id);
CREATE INDEX lessons_school_class_idx ON lessons (school_class_id);
CREATE INDEX lessons_room_idx ON lessons (room_id);
CREATE INDEX absences_teacher_idx ON absences (teacher_id);
CREATE INDEX absences_date_idx ON absences (absence_date);

COMMIT;
