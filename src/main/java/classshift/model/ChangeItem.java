package classshift.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A cancellation has no destination. Its destination getters return null and its periods are empty. */
public class ChangeItem {
    private ChangeType type;
    private AffectedLesson affectedLesson;
    private Teacher proposedTeacher;
    private Room proposedRoom;
    private LocalDate proposedDate;
    private Period proposedStartingPeriod;

    private ChangeItem(ChangeType type, AffectedLesson affectedLesson, Teacher teacher,
                       Room room, LocalDate date, Period start) {
        this.type = type;
        this.affectedLesson = Objects.requireNonNull(affectedLesson, "affectedLesson");
        if (type == ChangeType.CANCEL) {
            if (affectedLesson.getPriority() == LessonPriority.REQUIRED) {
                throw new IllegalArgumentException("A required lesson cannot be cancelled");
            }
            return;
        }

        proposedTeacher = Objects.requireNonNull(teacher, "proposedTeacher");
        proposedRoom = Objects.requireNonNull(room, "proposedRoom");
        proposedDate = Objects.requireNonNull(date, "proposedDate");
        proposedStartingPeriod = Objects.requireNonNull(start, "proposedStartingPeriod");
        int duration = getLesson().getPeriods().size();
        if (start.getNumber() + duration - 1 > 8) {
            throw new IllegalArgumentException("Lesson would end after period 8");
        }
        if (type == ChangeType.SUBSTITUTE && teacher.equals(getLesson().getTeacher())) {
            throw new IllegalArgumentException("A substitute must be a different teacher");
        }
    }

    public static ChangeItem cancel(AffectedLesson affected) {
        return new ChangeItem(ChangeType.CANCEL, affected, null, null, null, null);
    }

    public static ChangeItem move(AffectedLesson affected, LocalDate date, Room room, Period start) {
        Teacher teacher = affected.getLesson().getTeacher();
        return new ChangeItem(ChangeType.MOVE, affected, teacher, room, date, start);
    }

    public static ChangeItem substitute(AffectedLesson affected, Teacher teacher, LocalDate date,
                                        Room room, Period start) {
        return new ChangeItem(ChangeType.SUBSTITUTE, affected, teacher, room, date, start);
    }

    public ChangeType getType() {
        return type;
    }

    public Lesson getLesson() {
        return affectedLesson.getLesson();
    }

    public LocalDate getOriginalDate() {
        return affectedLesson.getOriginalDate();
    }

    public LessonPriority getPriority() {
        return affectedLesson.getPriority();
    }

    public LocalDate getProposedDate() {
        return proposedDate;
    }

    public Teacher getProposedTeacher() {
        return proposedTeacher;
    }

    public Room getProposedRoom() {
        return proposedRoom;
    }

    public Period getProposedStartingPeriod() {
        return proposedStartingPeriod;
    }

    public List<Period> getProposedPeriods() {
        if (type == ChangeType.CANCEL) {
            return List.of();
        }
        List<Period> periods = new ArrayList<>();
        int duration = getLesson().getPeriods().size();
        for (int i = 0; i < duration; i++) {
            periods.add(new Period(proposedStartingPeriod.getNumber() + i));
        }
        return List.copyOf(periods);
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof ChangeItem)) {
            return false;
        }
        ChangeItem other = (ChangeItem) obj;
        return type == other.type && affectedLesson.equals(other.affectedLesson)
                && Objects.equals(proposedTeacher, other.proposedTeacher)
                && Objects.equals(proposedRoom, other.proposedRoom)
                && Objects.equals(proposedDate, other.proposedDate)
                && Objects.equals(proposedStartingPeriod, other.proposedStartingPeriod);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, affectedLesson, proposedTeacher, proposedRoom,
                proposedDate, proposedStartingPeriod);
    }

    @Override
    public String toString() {
        return "ChangeItem[type=" + type + ", lesson=" + getLesson()
                + ", originalDate=" + getOriginalDate() + ", priority=" + getPriority()
                + ", proposedTeacher=" + proposedTeacher + ", proposedRoom=" + proposedRoom
                + ", proposedDate=" + proposedDate + ", proposedStartingPeriod=" + proposedStartingPeriod + "]";
    }
}
