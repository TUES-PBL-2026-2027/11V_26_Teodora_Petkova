package classshift.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public class Absence {
    private String id;
    private Teacher teacher;
    private LocalDate date;
    private List<Period> periods;

    public Absence(String id, Teacher teacher, LocalDate date, List<Period> periods) {
        EntityId.validate(id);
        Objects.requireNonNull(teacher, "teacher");
        Objects.requireNonNull(date, "date");
        periods = Period.orderedCopy(periods);
        this.id = id;
        this.teacher = teacher;
        this.date = date;
        this.periods = periods;
    }

    public String getId() {
        return id;
    }

    public Teacher getTeacher() {
        return teacher;
    }

    public LocalDate getDate() {
        return date;
    }

    public List<Period> getPeriods() {
        return periods;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Absence)) {
            return false;
        }
        Absence other = (Absence) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Absence[id=" + id + ", teacher=" + teacher
                + ", date=" + date
                + ", periods=" + periods + "]";
    }
}
