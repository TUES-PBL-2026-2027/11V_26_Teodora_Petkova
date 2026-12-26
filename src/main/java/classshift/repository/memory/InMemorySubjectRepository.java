package classshift.repository.memory;

import classshift.model.Subject;
import classshift.repository.SubjectRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemorySubjectRepository implements SubjectRepository {
    private LinkedHashMap<String, Subject> entries = new LinkedHashMap<>();

    @Override
    public void save(Subject subject) {
        Objects.requireNonNull(subject, "subject");
        entries.put(subject.getId(), subject);
    }

    @Override
    public Subject findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<Subject> findAll() {
        return new ArrayList<>(entries.values());
    }
}
