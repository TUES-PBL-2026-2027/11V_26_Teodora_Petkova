
# ClassShift

A school timetable management system that generates
schedule change proposals in case of teacher absences.

## Technologies

- Java 21
- Maven
- PostgreSQL
- JDBC
- JUnit 5
- Docker Compose

## Build and run

```bash
mvn clean package
java -cp target/classes classshift.Main
```

## Local PostgreSQL 17

Run these commands from the project root with Docker Compose running. PostgreSQL
and `psql` run inside the container. The default Java tests use in-memory repositories.

On a new checkout, copy the example once and replace the sample password in
`.env` before starting the database. Keep this file local and out of Git.

```bash
cp -n .env.example .env
```

Set `POSTGRES_USER` and `POSTGRES_PASSWORD` in `.env`. The database is named
`classshift`. Set `POSTGRES_PORT` to change the host port from the default
`5432`. The port is published only on `127.0.0.1`. This development setup
uses `POSTGRES_PORT=5433` because port 5432 was occupied. Inside the container
PostgreSQL still uses 5432, so the commands below work with either host port.

Validate the configuration without printing credentials, start the database
and check that the service is healthy.

```bash
docker compose config --quiet
docker compose up -d --wait db
docker compose ps
docker compose exec db sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

Open an interactive SQL session and use `\q` to exit.

```bash
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

Stop the service and keep the named data volume.

```bash
docker compose down
```

**Warning! `docker compose down -v` deletes the database volume and all stored data.**

PostgreSQL runs scripts from the read-only `database/init/` mount automatically
only when it first initializes an empty data volume. Restarting with an existing
volume does not apply newly added scripts or reset the database credentials.
The named volume `postgres_data` survives `docker compose restart db` and
`docker compose down`. Start the service again with `docker compose up -d --wait db`.

### Java tests and JDBC configuration

Run the unit tests without a database from the project root.

```bash
mvn clean test
```

Java reads process environment variables. Docker Compose reads `.env` separately.
The host-side JDBC client requires `POSTGRES_USER`, `POSTGRES_PASSWORD` and
`POSTGRES_PORT` (the published port, currently `5433`). Optional Java overrides
are `POSTGRES_HOST` (default `127.0.0.1`) and `POSTGRES_DB` (default `classshift`).
Changing the Java overrides does not create or rename a Compose database.

With PostgreSQL running, run the unit tests and the separate PostgreSQL test
execution. In Bash or Zsh, use the following subshell only with a trusted,
shell-compatible local `.env`. Quote special characters in shell values.

```bash
(
  set -a
  . ./.env || exit 1
  set +a
  mvn -Ppostgres clean test
)
```

Alternatively, set these variables directly in the terminal or IDE and run
`mvn -Ppostgres clean test`. The profile runs `*IT.java` tests against the configured
database and fails if they are missing or cannot connect. See `target/postgres-reports/`.
The connection test runs only `SELECT 1` and `SELECT current_database()`.
Repository and workflow integration tests require permission to create schemas. Each test
creates a uniquely named `classshift_it_...` schema, applies both initialization
scripts and removes only that schema afterwards. Test connections use that schema
exclusively, keeping the demonstration tables in `public` separate.

### Runnable PostgreSQL demonstration

From the project root, with the trusted `.env` described above, run the following
on macOS or Linux using the standard local Maven cache. The database user needs
permission to create schemas. No manual seed load is required.

```bash
docker compose up -d --wait db
mvn clean package
(
  set -a
  . ./.env || exit 1
  set +a
  java -cp "target/classes:$HOME/.m2/repository/org/postgresql/postgresql/42.7.5/postgresql-42.7.5.jar" classshift.Main --postgres
)
```

The demo loads `database/seed/demo_data.sql` into a fresh isolated schema, registers
the mathematics teacher's absence for periods 3–4 next Monday and finds the
affected lesson in 11А. It ranks the alternatives for an OPTIONAL lesson and
approves the first one. A new application instance reads back the timetable and
notifications. Expect 11 alternatives, a day ending after period 4, five pending
notifications and zero new notifications on retry. No email is sent.

The schema is dropped on exit, including when an exception interrupts the demo.
You can repeat the command without changing the tables in `public`. The manual
seed command below is for exploring the data separately in `public`.

`new JdbcApplication(connections, clock)` wires all ten repositories to the
timetable, absence analysis, scheduling, ranking, approval and notification
services. The default launcher still works without a database. Services also
accept in-memory repositories through their existing constructors.

### Schema and demo data

Fresh volumes run `01_core_schema.sql` followed by `02_workflow_schema.sql`.
For an older volume, check installed tables first and run **only missing scripts**
in order. Each schema file uses its own transaction and is intended to run once.

```bash
docker compose exec db sh -c 'psql -X -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "\dt public.*"'
docker compose exec -T db sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /docker-entrypoint-initdb.d/01_core_schema.sql'
docker compose exec -T db sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /docker-entrypoint-initdb.d/02_workflow_schema.sql'
```

Load the optional [fictional timetable](docs/demo-scenarios.md) from the project root.
The seed is separate from initialization. Repeating a complete load is a no-op.
Partial or conflicting keys cause a rollback. Inspect collisions before retrying.

```bash
docker compose exec -T db sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f -' < database/seed/demo_data.sql
```

Verify the schema with or without the demo. The script rolls back its probes.
When demo classes are present it also checks the timetable and working hours.

```bash
docker compose exec -T db sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f -' < database/verify_schema.sql
```

### The 14 tables

| Tables | Purpose |
| --- | --- |
| `teachers`, `subjects`, `school_classes`, `rooms` | Named resources with text IDs |
| `students` | School email as the primary key and a class reference |
| `lessons`, `lesson_periods` | Recurring assignments and their distinct teaching periods |
| `absences`, `absence_periods` | Teacher absences by date with potentially separate periods |
| `teacher_availability`, `teacher_availability_periods` | Weekday schedules and permitted periods |
| `proposals`, `proposal_changes` | Decisions and ordered changes, unique per original occurrence within a proposal |
| `notifications` | One status per proposal and student |

ISO weekdays run from 1 (Monday) to 7 (Sunday). Working availability uses 1–5.
Teaching periods run from 1 to 8. Java enforces nonempty consecutive lesson blocks
and nonempty absences. A trigger checks the source weekday, valid lesson block,
substitute identity and destination end period when writing a change. Scheduling
and conflict resolution stay in Java. JDBC repositories are available for
teachers, subjects, school classes, rooms, students, weekly teacher availability,
recurring lessons, dated absences, proposals and notifications.
Lessons and absences are saved with all
their periods in one transaction. Referenced lessons allow only unchanged saves.
Saving a student updates the class for the exact email address. Saving availability
replaces a single weekday's periods in one transaction. An empty list keeps the
weekday entry. Approval creates local pending notifications. No email is sent.
See [persistence notes](docs/workflow-persistence.md) for transaction requirements
and the risks of editing lessons referenced by proposals.

## Development status

The project is currently under development.

Developed as an Object-Oriented Programming project at TUES.

## Teacher working availability

Configure working periods separately for each teacher and weekday (Monday to Friday).
A missing entry or an empty list prevents new assignments on that day. Every period
of a proposed lesson must be covered, including both periods of a double lesson.
Timetable administrators must keep recurring lessons consistent with working hours.
Changing availability does not edit existing lessons or approved changes. Validation
checks new assignments again immediately before approval.
