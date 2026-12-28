package classshift.strategy;

import classshift.model.AffectedLesson;
import classshift.model.Proposal;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

public interface SchedulingStrategy {
    static boolean isTeachingDate(LocalDate date, LocalDate today) {
        return !date.isBefore(today) && date.getDayOfWeek().getValue() <= DayOfWeek.FRIDAY.getValue();
    }

    List<Proposal> generateProposals(AffectedLesson affected);
}
