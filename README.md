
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
and `psql` run inside the container. The Java tests still use in-memory repositories.

On a new checkout, copy the example once and replace the sample password in
`.env` before starting the database. Keep this file local and out of Git.

```bash
cp -n .env.example .env
```

Set `POSTGRES_USER` and `POSTGRES_PASSWORD` in `.env`. The database is named
`classshift`. Set `POSTGRES_PORT` to change the host port from the default
`5432`. The port is published only on `127.0.0.1`.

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
Apply later SQL files explicitly to an existing database.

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
