package classshift.repository.memory;

import classshift.model.Absence;
import classshift.model.Teacher;
import classshift.repository.AbsenceRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryAbsenceRepository implements AbsenceRepository {
    private LinkedHashMap<String, Absence> entries = new LinkedHashMap<>();

    @Override
    public void save(Absence absence) {
        Objects.requireNonNull(absence, "absence");
        entries.put(absence.getId(), absence);
    }

    @Override
    public Absence findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<Absence> findAll() {
        return new ArrayList<>(entries.values());
    }

    @Override
    public List<Absence> findByDate(LocalDate date) {
        List<Absence> matches = new ArrayList<>();
        for (Absence absence : entries.values()) {
            if (absence.getDate().equals(date)) {
                matches.add(absence);
            }
        }
        return matches;
    }

    @Override
    public List<Absence> findByTeacher(Teacher teacher) {
        List<Absence> matches = new ArrayList<>();
        for (Absence absence : entries.values()) {
            if (absence.getTeacher().equals(teacher)) {
                matches.add(absence);
            }
        }
        return matches;
    }
}
