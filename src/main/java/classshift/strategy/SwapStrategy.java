package classshift.strategy;

import classshift.model.*;
import classshift.service.ProposalValidator;
import classshift.service.TimetableService;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class SwapStrategy implements SchedulingStrategy {
    private final TimetableService timetable;
    private final ProposalValidator validator;

    public SwapStrategy(TimetableService timetable, ProposalValidator validator) {
        this.timetable = timetable;
        this.validator = validator;
    }

    @Override
    public List<Proposal> generateProposals(AffectedLesson affected) {
        List<Proposal> result = new ArrayList<>();
        List<ScheduledLesson> day;
        try {
            day = timetable.getTimetable(affected.getOriginalDate());
        } catch (IllegalStateException conflict) {
            // Conflicting approvals leave no unambiguous timetable to swap against.
            return result;
        }

        for (ScheduledLesson candidate : day) {
            if (isCandidate(affected, candidate)) {
                Proposal swap = createSwap(affected, candidate);
                if (validator.validate(swap).isValid()) {
                    result.add(swap);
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
                && Collections.disjoint(lesson.getPeriods(), candidate.getPeriods());
    }

    private Proposal createSwap(AffectedLesson affected, ScheduledLesson candidate) {
        Lesson lesson = affected.getLesson();
        // REQUIRED is a movement-only placeholder, not the candidate's actual
        // educational priority. It must be excluded from future priority scoring.
        AffectedLesson partner = new AffectedLesson(candidate.getLesson(), candidate.getOriginalDate(),
                LessonPriority.REQUIRED);
        ChangeItem first = ChangeItem.move(affected, candidate.getDate(), lesson.getRoom(),
                candidate.getPeriods().get(0));
        ChangeItem second = ChangeItem.move(partner, affected.getOriginalDate(), candidate.getRoom(),
                lesson.getPeriods().get(0));
        return new Proposal(UUID.randomUUID().toString(), LocalDate.now(), List.of(first, second));
    }
}
