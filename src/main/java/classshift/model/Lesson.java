package classshift.model;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Objects;

/** One weekly timetable entry, including all periods of a multi-period lesson. */
public class Lesson {
    private String id;
    private DayOfWeek dayOfWeek;
    private Teacher teacher;
    private Subject subject;
    private SchoolClass schoolClass;
    private Room room;
    private List<Period> periods;

    public Lesson(String id, DayOfWeek dayOfWeek, Teacher teacher, Subject subject, SchoolClass schoolClass,
                  Room room, List<Period> periods) {
        EntityId.validate(id);
        Objects.requireNonNull(dayOfWeek, "dayOfWeek");
        Objects.requireNonNull(teacher, "teacher");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(schoolClass, "schoolClass");
        Objects.requireNonNull(room, "room");
        periods = Period.orderedCopy(periods);
        for (int i = 1; i < periods.size(); i++) {
            if (periods.get(i).getNumber() - periods.get(i - 1).getNumber() != 1) {
                throw new IllegalArgumentException("Lesson periods must be consecutive");
            }
        }
        this.id = id;
        this.dayOfWeek = dayOfWeek;
        this.teacher = teacher;
        this.subject = subject;
        this.schoolClass = schoolClass;
        this.room = room;
        this.periods = periods;
    }

    public String getId() {
        return id;
    }

    public DayOfWeek getDayOfWeek() {
        return dayOfWeek;
    }

    public Teacher getTeacher() {
        return teacher;
    }

    public Subject getSubject() {
        return subject;
    }

    public SchoolClass getSchoolClass() {
        return schoolClass;
    }

    public Room getRoom() {
        return room;
    }

    public List<Period> getPeriods() {
        return periods;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Lesson)) {
            return false;
        }
        Lesson other = (Lesson) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Lesson[id=" + id + ", dayOfWeek=" + dayOfWeek
                + ", teacher=" + teacher
                + ", subject=" + subject
                + ", schoolClass=" + schoolClass
                + ", room=" + room
                + ", periods=" + periods + "]";
    }
}
