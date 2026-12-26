package classshift.repository;

import classshift.model.SchoolClass;

import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface SchoolClassRepository {
    void save(SchoolClass schoolClass);

    SchoolClass findById(String id);

    List<SchoolClass> findAll();
}
