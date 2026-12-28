package classshift.strategy;

import classshift.model.*;
import classshift.service.ProposalValidator;
import classshift.service.TimetableService;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class SwapStrategy implements SchedulingStrategy {
    private final TimetableService timetable;
    private final ProposalValidator validator;
    private final Clock clock;

    /** Use the system's local date by default. Tests can supply a fixed clock. */
    public SwapStrategy(TimetableService timetable, ProposalValidator validator) {
        this(timetable, validator, Clock.systemDefaultZone());
    }

    public SwapStrategy(TimetableService timetable, ProposalValidator validator, Clock clock) {
        this.clock = clock;
        this.timetable = timetable;
        this.validator = validator;
    }

    @Override
    public List<Proposal> generateProposals(AffectedLesson affected) {
        List<Proposal> result = new ArrayList<>();
        LocalDate today = LocalDate.now(clock);
        LocalDate original = affected.getOriginalDate();
        int daysUntilFriday = DayOfWeek.FRIDAY.getValue() - original.getDayOfWeek().getValue();
        // Both directions of a swap change the original day.
        if (!SchedulingStrategy.isTeachingDate(original, today)) {
            return result;
        }

        for (int offset = 0; offset <= daysUntilFriday; offset++) {
            LocalDate date = original.plusDays(offset);
            List<ScheduledLesson> day;
            try {
                day = timetable.getTimetable(date);
            } catch (TimetableService.ConflictingApprovalsException conflict) {
                // An ambiguous source rules out every swap, otherwise skip only this day.
                if (date.equals(original)) {
                    return result;
                }
                continue;
            }

            // Lesson identity plus the date identifies one unchanged occurrence.
            Set<Lesson> seen = new HashSet<>();
            for (ScheduledLesson candidate : day) {
                if (isCandidate(affected, candidate) && seen.add(candidate.getLesson())) {
                    Proposal swap = createSwap(affected, candidate, today);
                    if (validator.validate(swap).isValid()) {
                        result.add(swap);
                    }
                }
            }
        }
        return result;
    }

    private boolean isCandidate(AffectedLesson affected, ScheduledLesson candidate) {
        Lesson lesson = affected.getLesson();
        return !candidate.isChanged()
                && !candidate.matches(affected)
                && lesson.getSchoolClass().equals(candidate.getLesson().getSchoolClass())
                && lesson.getPeriods().size() == candidate.getPeriods().size()
                && (!candidate.getDate().equals(affected.getOriginalDate())
                    || Collections.disjoint(lesson.getPeriods(), candidate.getPeriods()));
    }

    private Proposal createSwap(AffectedLesson affected, ScheduledLesson candidate, LocalDate today) {
        Lesson lesson = affected.getLesson();
        // REQUIRED is a movement-only placeholder, not the candidate's actual
        // educational priority. It must be excluded from future priority scoring.
        AffectedLesson partner = new AffectedLesson(candidate.getLesson(), candidate.getOriginalDate(),
                LessonPriority.REQUIRED);
        ChangeItem first = ChangeItem.move(affected, candidate.getDate(), lesson.getRoom(),
                candidate.getPeriods().get(0));
        ChangeItem second = ChangeItem.move(partner, affected.getOriginalDate(), candidate.getRoom(),
                lesson.getPeriods().get(0));
        return new Proposal(UUID.randomUUID().toString(), today, List.of(first, second));
    }
}
