package classshift.model;

import java.time.LocalDate;
import java.util.List;

/** A weekly occurrence as it will actually be taught, before assigning a priority. */
public class ScheduledLesson implements Comparable<ScheduledLesson> {
    private final Lesson lesson;
    private final LocalDate originalDate;
    private final LocalDate date;
    private final Teacher teacher;
    private final Room room;
    private final List<Period> periods;
    private final boolean changed;

    public ScheduledLesson(Lesson lesson, LocalDate date) {
        if (lesson.getDayOfWeek() != date.getDayOfWeek()) {
            throw new IllegalArgumentException("Date does not match the weekly lesson");
        }
        this.lesson = lesson;
        originalDate = date;
        this.date = date;
        teacher = lesson.getTeacher();
        room = lesson.getRoom();
        periods = lesson.getPeriods();
        changed = false;
    }

    public ScheduledLesson(ChangeItem change) {
        if (change.getType() == ChangeType.CANCEL) {
            throw new IllegalArgumentException("A cancelled lesson cannot be scheduled");
        }
        lesson = change.getLesson();
        originalDate = change.getOriginalDate();
        date = change.getProposedDate();
        teacher = change.getProposedTeacher();
        room = change.getProposedRoom();
        periods = change.getProposedPeriods();
        changed = true;
    }

    public Lesson getLesson() {
        return lesson;
    }

    public LocalDate getOriginalDate() {
        return originalDate;
    }

    public LocalDate getDate() {
        return date;
    }

    public Teacher getTeacher() {
        return teacher;
    }

    public Room getRoom() {
        return room;
    }

    public List<Period> getPeriods() {
        return periods;
    }

    public boolean isChanged() {
        return changed;
    }

    public boolean matches(AffectedLesson affected) {
        return affected != null && lesson.equals(affected.getLesson())
                && originalDate.equals(affected.getOriginalDate());
    }

    @Override
    public int compareTo(ScheduledLesson other) {
        int byDate = date.compareTo(other.date);
        if (byDate != 0) {
            return byDate;
        }
        return periods.get(0).compareTo(other.periods.get(0));
    }
}
