package classshift.repository;

import classshift.model.Absence;
import classshift.model.Teacher;

import java.time.LocalDate;
import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface AbsenceRepository {
    void save(Absence absence);

    Absence findById(String id);

    List<Absence> findAll();

    List<Absence> findByDate(LocalDate date);

    List<Absence> findByTeacher(Teacher teacher);
}
