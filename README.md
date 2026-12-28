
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
