package classshift.model;

import java.time.LocalDate;
import java.util.Objects;

/** One occurrence of a weekly lesson, with its priority for that date. */
public class AffectedLesson {
    private Lesson lesson;
    private LocalDate originalDate;
    private LessonPriority priority;

    public AffectedLesson(Lesson lesson, LocalDate originalDate, LessonPriority priority) {
        this.lesson = Objects.requireNonNull(lesson, "lesson");
        this.originalDate = Objects.requireNonNull(originalDate, "originalDate");
        this.priority = Objects.requireNonNull(priority, "priority");
        if (originalDate.getDayOfWeek() != lesson.getDayOfWeek()) {
            throw new IllegalArgumentException("Date does not match the weekly lesson");
        }
    }

    public Lesson getLesson() {
        return lesson;
    }

    public LocalDate getOriginalDate() {
        return originalDate;
    }

    public LessonPriority getPriority() {
        return priority;
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof AffectedLesson)) {
            return false;
        }
        AffectedLesson other = (AffectedLesson) obj;
        return lesson.equals(other.lesson) && originalDate.equals(other.originalDate)
                && priority == other.priority;
    }

    @Override
    public int hashCode() {
        return Objects.hash(lesson, originalDate, priority);
    }
}
