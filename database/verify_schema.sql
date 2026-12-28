-- Run with psql -v ON_ERROR_STOP=1. All probes and helper functions are rolled back.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL search_path = public, pg_catalog;

CREATE FUNCTION pg_temp.require(ok boolean, description text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF ok IS NOT TRUE THEN
        RAISE EXCEPTION 'Verification failed: %', description;
    END IF;
END $$;

-- Compare actual key columns in declaration order, including both sides of each FK.
DO $$
DECLARE
    item record;
    checked integer := 0;
BEGIN
    FOR item IN SELECT * FROM (VALUES
        ('teachers','id'), ('subjects','id'), ('school_classes','id'), ('rooms','id'),
        ('students','school_email'), ('lessons','id'), ('lesson_periods','lesson_id,period_number'),
        ('absences','id'), ('absence_periods','absence_id,period_number'),
        ('teacher_availability','teacher_id,day_of_week'),
        ('teacher_availability_periods','teacher_id,day_of_week,period_number'),
        ('proposals','id'), ('proposal_changes','proposal_id,position'), ('notifications','id')
    ) AS expected(tbl, cols) LOOP
        PERFORM pg_temp.require(EXISTS (
            SELECT FROM pg_class t JOIN pg_constraint c ON c.conrelid = t.oid
            WHERE t.relnamespace = 'public'::regnamespace AND t.relname = item.tbl
              AND t.relkind = 'r' AND c.contype = 'p' AND c.convalidated
              AND (SELECT string_agg(a.attname, ',' ORDER BY k.n)
                   FROM unnest(c.conkey) WITH ORDINALITY AS k(num,n)
                   JOIN pg_attribute a ON a.attrelid=t.oid AND a.attnum=k.num) = item.cols
        ), 'table or primary key: ' || item.tbl);
        checked := checked + 1;
    END LOOP;
    RAISE NOTICE '% tables and primary keys verified', checked;
    checked := 0;
    FOR item IN SELECT * FROM (VALUES
        ('students','school_class_id','school_classes','id'),
        ('lessons','school_class_id','school_classes','id'), ('lessons','teacher_id','teachers','id'),
        ('lessons','room_id','rooms','id'), ('lessons','subject_id','subjects','id'),
        ('lesson_periods','lesson_id','lessons','id'), ('absences','teacher_id','teachers','id'),
        ('absence_periods','absence_id','absences','id'), ('teacher_availability','teacher_id','teachers','id'),
        ('teacher_availability_periods','teacher_id,day_of_week','teacher_availability','teacher_id,day_of_week'),
        ('proposal_changes','proposal_id','proposals','id'), ('proposal_changes','original_lesson_id','lessons','id'),
        ('proposal_changes','destination_teacher_id','teachers','id'),
        ('proposal_changes','destination_room_id','rooms','id'),
        ('notifications','proposal_id','proposals','id'), ('notifications','student_id','students','school_email')
    ) AS expected(tbl, cols, parent, refs) LOOP
        PERFORM pg_temp.require(EXISTS (
            SELECT FROM pg_constraint c
            WHERE c.contype='f' AND c.convalidated AND c.conrelid=('public.' || item.tbl)::regclass
              AND c.confrelid=('public.' || item.parent)::regclass
              AND (SELECT string_agg(a.attname, ',' ORDER BY k.n) = item.cols
                      AND string_agg(b.attname, ',' ORDER BY k.n) = item.refs
                   FROM unnest(c.conkey, c.confkey) WITH ORDINALITY AS k(src,dst,n)
                   JOIN pg_attribute a ON a.attrelid=c.conrelid AND a.attnum=k.src
                   JOIN pg_attribute b ON b.attrelid=c.confrelid AND b.attnum=k.dst)
        ), 'foreign key: ' || item.tbl || '.' || item.cols);
        checked := checked + 1;
    END LOOP;
    RAISE NOTICE '% foreign keys verified', checked;
END $$;

-- Demo checks run only when demo data is present. Include collisions with other lessons.
CREATE TEMP VIEW weekly_slots AS
    SELECT l.*, p.period_number FROM lessons l JOIN lesson_periods p ON p.lesson_id=l.id;

DO $$
DECLARE
    resource text;
    collisions integer;
BEGIN
    IF NOT EXISTS (SELECT FROM school_classes WHERE id IN ('DEMO_11A','DEMO_11B')) THEN
        RAISE NOTICE 'No demo classes found. Skipping demo checks.';
        RETURN;
    END IF;
    PERFORM pg_temp.require((SELECT count(*) FROM school_classes WHERE id IN ('DEMO_11A','DEMO_11B'))=2,
                            'both demo classes');
    PERFORM pg_temp.require((SELECT count(*) FROM lessons WHERE starts_with(id,'DEMO_'))=45,
                            '45 demo lessons');
    PERFORM pg_temp.require((SELECT count(*) FROM teacher_availability WHERE starts_with(teacher_id,'DEMO_T_'))=40,
                            'eight weekly teacher schedules');
    PERFORM pg_temp.require(EXISTS (SELECT FROM teacher_availability WHERE teacher_id='DEMO_T_ART' AND day_of_week=5)
        AND NOT EXISTS (SELECT FROM teacher_availability_periods WHERE teacher_id='DEMO_T_ART' AND day_of_week=5),
        'explicit non-working Friday');
    PERFORM pg_temp.require(NOT EXISTS (
        SELECT FROM lessons l LEFT JOIN lesson_periods p ON l.id=p.lesson_id
        WHERE starts_with(l.id,'DEMO_') GROUP BY l.id
        HAVING count(p.period_number) NOT IN (1,2) OR max(p.period_number)-min(p.period_number)+1 <> count(*)
    ), 'single or consecutive double lessons');
    PERFORM pg_temp.require((SELECT count(*) FROM (
        SELECT school_class_id, day_of_week FROM weekly_slots WHERE starts_with(id,'DEMO_')
        AND day_of_week BETWEEN 1 AND 5 GROUP BY school_class_id, day_of_week
        HAVING count(*)=6 AND min(period_number)=1 AND max(period_number)=6
    ) days)=10, 'six periods each weekday for both classes');
    FOREACH resource IN ARRAY ARRAY['teacher_id','room_id','school_class_id'] LOOP
        EXECUTE format('SELECT count(*) FROM (
            SELECT FROM weekly_slots GROUP BY day_of_week, period_number, %I
            HAVING count(*) > 1 AND bool_or(starts_with(id, ''DEMO_''))
        ) conflicts', resource) INTO collisions;
        PERFORM pg_temp.require(collisions=0, resource || ' conflict');
        RAISE NOTICE '% conflicts: %', resource, collisions;
    END LOOP;
    PERFORM pg_temp.require(NOT EXISTS (
        SELECT FROM weekly_slots s LEFT JOIN teacher_availability_periods a
        USING (teacher_id, day_of_week, period_number)
        WHERE starts_with(s.id,'DEMO_') AND a.teacher_id IS NULL
    ), 'demo lesson outside working hours');
    RAISE NOTICE 'All demo lessons covered by working hours';
END $$;

-- Fail on success or on a different SQLSTATE. Each rejected statement has its
-- own subtransaction. 23505 = unique, 23503 = foreign key, 23514 = check.
CREATE FUNCTION pg_temp.expect_error(stmt text, expected text, detail text DEFAULT NULL) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    BEGIN
        EXECUTE stmt;
    EXCEPTION WHEN OTHERS THEN
        IF SQLSTATE <> expected OR (detail IS NOT NULL AND strpos(SQLERRM, detail)=0) THEN
            RAISE;
        END IF;
        RETURN;
    END;
    RAISE EXCEPTION 'Expected SQLSTATE % for %', expected, stmt;
END $$;

-- Reserved verification keys. An unexpected collision stops the script safely.
INSERT INTO teachers VALUES ('ProbeT','Test'),('ProbeS','Cover');
INSERT INTO subjects VALUES ('ProbeSub','Subject');
INSERT INTO rooms VALUES ('ProbeR','Room');
INSERT INTO school_classes VALUES ('ProbeC','Class');
INSERT INTO students VALUES ('probe@example.invalid','ProbeC');
INSERT INTO lessons VALUES ('ProbeL',1,'ProbeT','ProbeSub','ProbeC','ProbeR');
INSERT INTO lesson_periods VALUES ('ProbeL',3),('ProbeL',4);
INSERT INTO absences VALUES ('ProbeA','ProbeT',CURRENT_DATE);
INSERT INTO absence_periods VALUES ('ProbeA',1),('ProbeA',8);
INSERT INTO teacher_availability VALUES ('ProbeT',1),('ProbeT',2);
INSERT INTO teacher_availability_periods VALUES ('ProbeT',1,3),('ProbeT',1,4);

DO $$
BEGIN
    PERFORM pg_temp.require(EXISTS (SELECT FROM teacher_availability WHERE teacher_id='ProbeT' AND day_of_week=2)
        AND NOT EXISTS (SELECT FROM teacher_availability_periods WHERE teacher_id='ProbeT' AND day_of_week=2)
        AND NOT EXISTS (SELECT FROM teacher_availability WHERE teacher_id='ProbeT' AND day_of_week=3),
        'empty Tuesday versus unconfigured Wednesday');
    PERFORM pg_temp.expect_error($q$INSERT INTO students VALUES ('probe@example.invalid','ProbeC')$q$, '23505');
    PERFORM pg_temp.expect_error($q$INSERT INTO lesson_periods VALUES ('ProbeL',3)$q$, '23505');
    PERFORM pg_temp.expect_error($q$INSERT INTO absence_periods VALUES ('ProbeA',8)$q$, '23505');
    PERFORM pg_temp.expect_error($q$INSERT INTO teacher_availability VALUES ('ProbeT',1)$q$, '23505');
    PERFORM pg_temp.expect_error($q$INSERT INTO teacher_availability_periods VALUES ('ProbeT',1,4)$q$, '23505');
    PERFORM pg_temp.expect_error($q$INSERT INTO teacher_availability_periods VALUES ('ProbeT',3,4)$q$, '23503');
    PERFORM pg_temp.expect_error($q$INSERT INTO lesson_periods VALUES ('ProbeL',0)$q$, '23514');
    PERFORM pg_temp.expect_error($q$INSERT INTO absence_periods VALUES ('ProbeA',9)$q$, '23514');
    PERFORM pg_temp.expect_error($q$INSERT INTO teacher_availability_periods VALUES ('ProbeT',1,9)$q$, '23514');
    PERFORM pg_temp.expect_error($q$INSERT INTO teacher_availability VALUES ('ProbeT',6)$q$, '23514');
    PERFORM pg_temp.expect_error($q$UPDATE lessons SET day_of_week=8 WHERE id='ProbeL'$q$, '23514');
    RAISE NOTICE 'Core constraints verified';
END $$;

-- Use the next Monday (including today) for the temporary occurrences.
INSERT INTO proposals VALUES ('ProbeP',CURRENT_DATE,'PENDING'),('ProbeQ',CURRENT_DATE,'PENDING'),
                             ('ProbeDone',CURRENT_DATE,'APPROVED');
DO $$
DECLARE
    mon date := CURRENT_DATE + (8 - extract(isodow FROM CURRENT_DATE)::integer) % 7;
BEGIN
    INSERT INTO proposal_changes VALUES
        ('ProbeP',1,'ProbeL',mon+7,'REQUIRED','MOVE',mon+8,'ProbeR',7,NULL),
        ('ProbeP',0,'ProbeL',mon,'OPTIONAL','CANCEL',NULL,NULL,NULL,NULL),
        ('ProbeQ',0,'ProbeL',mon,'OPTIONAL','SUBSTITUTE',mon,'ProbeR',3,'ProbeS'),
        ('ProbeDone',0,'ProbeL',mon+14,'PREFERRED','CANCEL',NULL,NULL,NULL,NULL);
    PERFORM pg_temp.require((SELECT array_agg(change_type ORDER BY position) FROM proposal_changes
        WHERE proposal_id='ProbeP') = ARRAY['CANCEL','MOVE'], 'ordered changes');
    PERFORM pg_temp.require((SELECT count(*) FROM proposal_changes c JOIN proposals p ON p.id=c.proposal_id
        WHERE original_lesson_id='ProbeL' AND original_date=mon AND p.status='PENDING')=2, 'pending alternatives');
END $$;

INSERT INTO notifications VALUES ('ProbeN','ProbeDone','probe@example.invalid','PENDING');
DO $$
BEGIN
    PERFORM pg_temp.expect_error($q$UPDATE proposals SET status='SENT' WHERE id='ProbeP'$q$, '23514');
    PERFORM pg_temp.expect_error($q$UPDATE notifications SET status='APPROVED' WHERE id='ProbeN'$q$, '23514');
    PERFORM pg_temp.expect_error($q$INSERT INTO notifications VALUES ('ProbeOther','ProbeDone','probe@example.invalid','SENT')$q$, '23505');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET priority='HIGH' WHERE proposal_id='ProbeQ'$q$, '23514');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET change_type='SWAP' WHERE proposal_id='ProbeQ'$q$, '23514', 'proposal_changes_change_type_check');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET priority='REQUIRED' WHERE proposal_id='ProbeP' AND position=0$q$, '23514', 'no_required_cancellation');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET destination_date=CURRENT_DATE WHERE proposal_id='ProbeP' AND position=0$q$, '23514', 'valid_destination');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET destination_room_id=NULL WHERE proposal_id='ProbeP' AND position=1$q$, '23514', 'valid_destination');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET destination_teacher_id=NULL WHERE proposal_id='ProbeQ'$q$, '23514', 'valid_destination');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET destination_start_period=0 WHERE proposal_id='ProbeQ'$q$, '23514');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET position=0 WHERE proposal_id='ProbeP' AND position=1$q$, '23505');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET original_date=original_date-7 WHERE proposal_id='ProbeP' AND position=1$q$, '23505');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET original_date=original_date+1 WHERE proposal_id='ProbeQ'$q$, '23514', 'Original date');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET destination_teacher_id='ProbeT' WHERE proposal_id='ProbeQ'$q$, '23514', 'Substitute must differ');
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET destination_start_period=8 WHERE proposal_id='ProbeQ'$q$, '23514', 'after period 8');
    UPDATE lesson_periods SET period_number=6 WHERE lesson_id='ProbeL' AND period_number=4;
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET position=1 WHERE proposal_id='ProbeQ'$q$, '23514', 'nonempty consecutive block');
    DELETE FROM lesson_periods WHERE lesson_id='ProbeL';
    PERFORM pg_temp.expect_error($q$UPDATE proposal_changes SET position=1 WHERE proposal_id='ProbeQ'$q$, '23514', 'nonempty consecutive block');
    RAISE NOTICE 'Workflow constraints and trigger verified';
END $$;
ROLLBACK;
\echo 'Verification passed. All probes rolled back.'
