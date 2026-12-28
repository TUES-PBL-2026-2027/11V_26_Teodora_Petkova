-- Optional fictional data. Run with psql -v ON_ERROR_STOP=1 after both schemas.
BEGIN;

-- One dedicated teacher and room per subject makes the weekly blocks easy to read.
CREATE TEMP TABLE courses (
    code text PRIMARY KEY, teacher text, subject text, room text
) ON COMMIT DROP;
INSERT INTO courses VALUES
    ('EN',   'Ива Ангелова',    'Английски език',              '201'),
    ('MATH', 'Борис Велев',     'Математика',                  '202'),
    ('CS',   'Калина Милева',   'Програмиране',                'Компютърен кабинет 1'),
    ('BG',   'Никола Тодоров',  'Български език и литература', '203'),
    ('HIST', 'Дара Пенкова',    'История',                     '204'),
    ('PHYS', 'Павел Колев',     'Физика',                      'Лаборатория'),
    ('PE',   'Лилия Желева',    'Физическо възпитание',        'Салон'),
    ('ART',  'Румен Христов',   'Изобразително изкуство',      'Ателие');

CREATE TEMP TABLE demo_teachers ON COMMIT DROP AS
    SELECT 'DEMO_T_' || code AS id, teacher AS name FROM courses;
CREATE TEMP TABLE demo_subjects ON COMMIT DROP AS
    SELECT 'DEMO_S_' || code AS id, subject AS name FROM courses;
CREATE TEMP TABLE demo_rooms ON COMMIT DROP AS
    SELECT 'DEMO_R_' || code AS id, room AS name FROM courses;
CREATE TEMP TABLE demo_school_classes (LIKE school_classes) ON COMMIT DROP;
INSERT INTO demo_school_classes VALUES ('DEMO_11A', '11А'), ('DEMO_11B', '11Б');

CREATE TEMP TABLE demo_students (LIKE students) ON COMMIT DROP;
INSERT INTO demo_students VALUES
    ('ana.ilieva@example.invalid',    'DEMO_11A'),
    ('emil.dobrev@example.invalid',   'DEMO_11A'),
    ('mira.staneva@example.invalid',  'DEMO_11A'),
    ('teo.ivanov@example.invalid',    'DEMO_11A'),
    ('yara.koleva@example.invalid',   'DEMO_11A'),
    ('boril.georgiev@example.invalid','DEMO_11B'),
    ('lora.baeva@example.invalid',    'DEMO_11B'),
    ('martin.radev@example.invalid',  'DEMO_11B'),
    ('nina.kirilova@example.invalid', 'DEMO_11B'),
    ('simeon.valev@example.invalid',  'DEMO_11B');

CREATE TEMP TABLE demo_teacher_availability ON COMMIT DROP AS
    SELECT id AS teacher_id, day::smallint AS day_of_week
    FROM demo_teachers CROSS JOIN generate_series(1, 5) AS days(day);
-- Art teacher works periods 5 and 6 Monday through Thursday and has Friday off.
CREATE TEMP TABLE demo_teacher_availability_periods ON COMMIT DROP AS
    SELECT teacher_id, day_of_week, p::smallint AS period_number
    FROM demo_teacher_availability CROSS JOIN generate_series(1, 6) AS slots(p)
    WHERE teacher_id <> 'DEMO_T_ART' OR (day_of_week < 5 AND p >= 5);

-- Each row is one lesson. ISO weekday, start period and duration are explicit.
CREATE TEMP TABLE blocks (
    class_code text, weekday smallint, course text, start_at smallint, duration smallint
) ON COMMIT DROP;
INSERT INTO blocks VALUES
    ('11A',1,'EN',1,2),   ('11A',1,'MATH',3,2), ('11A',1,'CS',5,2),
    ('11B',1,'BG',1,2),   ('11B',1,'HIST',3,1), ('11B',1,'PHYS',4,1),
    ('11B',1,'PE',5,1),   ('11B',1,'ART',6,1),

    ('11A',2,'BG',1,2),   ('11A',2,'CS',3,2),   ('11A',2,'HIST',5,1), ('11A',2,'PE',6,1),
    ('11B',2,'EN',1,2),   ('11B',2,'MATH',3,2), ('11B',2,'PHYS',5,1), ('11B',2,'ART',6,1),

    ('11A',3,'PHYS',1,1), ('11A',3,'MATH',2,1), ('11A',3,'BG',3,1),
    ('11A',3,'EN',4,1),   ('11A',3,'ART',5,1),  ('11A',3,'PE',6,1),
    ('11B',3,'CS',1,2),   ('11B',3,'HIST',3,1), ('11B',3,'PHYS',4,1), ('11B',3,'EN',5,2),

    ('11A',4,'CS',1,2),   ('11A',4,'MATH',3,1), ('11A',4,'HIST',4,1),
    ('11A',4,'PHYS',5,1), ('11A',4,'ART',6,1),
    ('11B',4,'BG',1,2),   ('11B',4,'PE',3,1),   ('11B',4,'MATH',4,1), ('11B',4,'CS',5,2),

    ('11A',5,'EN',1,1),   ('11A',5,'BG',2,1),   ('11A',5,'MATH',3,2),
    ('11A',5,'CS',5,1),   ('11A',5,'PE',6,1),
    ('11B',5,'MATH',1,2), ('11B',5,'EN',3,1),   ('11B',5,'BG',4,1),
    ('11B',5,'HIST',5,1), ('11B',5,'PHYS',6,1);

CREATE TEMP TABLE demo_lessons ON COMMIT DROP AS
    SELECT 'DEMO_' || class_code || '_' || weekday || '_' || course AS id,
           weekday AS day_of_week, 'DEMO_T_' || course AS teacher_id,
           'DEMO_S_' || course AS subject_id, 'DEMO_' || class_code AS school_class_id,
           'DEMO_R_' || course AS room_id
    FROM blocks;
CREATE TEMP TABLE demo_lesson_periods ON COMMIT DROP AS
    SELECT 'DEMO_' || class_code || '_' || weekday || '_' || course AS lesson_id,
           p::smallint AS period_number
    FROM blocks CROSS JOIN LATERAL generate_series(start_at, start_at + duration - 1) AS slots(p);

-- A complete match is a no-op. Otherwise insert the entire set atomically.
-- Any existing key collision aborts the transaction instead of merging or overwriting data.
DO $$
DECLARE
    tables text[] := ARRAY['teachers','subjects','rooms','school_classes','students',
        'teacher_availability','teacher_availability_periods','lessons','lesson_periods'];
    target text;
    missing boolean;
BEGIN
    FOREACH target IN ARRAY tables LOOP
        EXECUTE format('SELECT EXISTS (TABLE pg_temp.%I EXCEPT TABLE public.%I)', 'demo_' || target, target)
            INTO missing;
        EXIT WHEN missing;
    END LOOP;
    IF missing THEN
        FOREACH target IN ARRAY tables LOOP
            EXECUTE format('INSERT INTO public.%I SELECT * FROM pg_temp.%I', target, 'demo_' || target);
        END LOOP;
        RAISE NOTICE 'Demo data inserted';
    ELSE
        RAISE NOTICE 'Demo rows already present';
    END IF;
END $$;
COMMIT;
