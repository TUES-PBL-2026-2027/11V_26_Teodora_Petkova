package classshift.repository.memory;

import classshift.model.SchoolClass;
import classshift.repository.SchoolClassRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemorySchoolClassRepository implements SchoolClassRepository {
    private LinkedHashMap<String, SchoolClass> entries = new LinkedHashMap<>();

    @Override
    public void save(SchoolClass schoolClass) {
        Objects.requireNonNull(schoolClass, "schoolClass");
        entries.put(schoolClass.getId(), schoolClass);
    }

    @Override
    public SchoolClass findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<SchoolClass> findAll() {
        return new ArrayList<>(entries.values());
    }
}
