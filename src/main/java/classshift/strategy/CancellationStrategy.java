package classshift.strategy;

import classshift.model.AffectedLesson;
import classshift.model.ChangeItem;
import classshift.model.LessonPriority;
import classshift.model.Period;
import classshift.model.Proposal;
import classshift.model.ScheduledLesson;
import classshift.service.ProposalValidator;
import classshift.service.TimetableService;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

public class CancellationStrategy implements SchedulingStrategy {
    private final TimetableService timetable;
    private final ProposalValidator validator;
    private final Clock clock;

    public CancellationStrategy(TimetableService timetable, ProposalValidator validator) {
        this(timetable, validator, Clock.systemDefaultZone());
    }

    public CancellationStrategy(TimetableService timetable, ProposalValidator validator, Clock clock) {
        this.timetable = timetable;
        this.validator = validator;
        this.clock = clock;
    }

    @Override
    public List<Proposal> generateProposals(AffectedLesson affected) {
        LocalDate today = LocalDate.now(clock);
        if (affected.getPriority() == LessonPriority.REQUIRED
                || !SchedulingStrategy.isTeachingDate(affected.getOriginalDate(), today)) {
            return List.of();
        }

        ChangeItem cancellation = ChangeItem.cancel(affected);
        Proposal proposal = new Proposal(UUID.randomUUID().toString(), today, List.of(cancellation));
        if (!validator.validate(proposal).isValid()) {
            return List.of();
        }
        List<Proposal> results = new ArrayList<>();
        results.add(proposal);

        // TimetableService returns the effective day in chronological order.
        List<ScheduledLesson> remaining = new ArrayList<>();
        for (ScheduledLesson lesson : timetable.getTimetable(affected.getOriginalDate())) {
            if (!lesson.matches(affected)
                    && lesson.getLesson().getSchoolClass().equals(affected.getLesson().getSchoolClass())) {
                remaining.add(lesson);
            }
        }

        TreeSet<Period> occupied = occupiedPeriods(remaining);
        List<Period> freed = affected.getLesson().getPeriods();
        // Existing gaps alone do not justify moving a lesson.
        if (occupied.isEmpty() || freed.getFirst().compareTo(occupied.first()) <= 0
                || freed.getLast().compareTo(occupied.last()) >= 0) {
            return results;
        }

        int gaps = internalGaps(occupied);
        addCompaction(results, proposal, remaining, remaining.getLast(), gaps);
        if (remaining.size() > 1) {
            addCompaction(results, proposal, remaining, remaining.getFirst(), gaps);
        }
        return results;
    }

    private TreeSet<Period> occupiedPeriods(List<ScheduledLesson> day) {
        TreeSet<Period> occupied = new TreeSet<>();
        for (ScheduledLesson lesson : day) {
            occupied.addAll(lesson.getPeriods());
        }
        return occupied;
    }

    private int internalGaps(TreeSet<Period> occupied) {
        if (occupied.isEmpty()) {
            return 0;
        }
        return occupied.last().getNumber() - occupied.first().getNumber() + 1 - occupied.size();
    }

    private void addCompaction(List<Proposal> results, Proposal fallback, List<ScheduledLesson> remaining,
                               ScheduledLesson candidate, int gaps) {
        ChangeItem cancellation = fallback.getChanges().getFirst();
        List<Period> freed = cancellation.getLesson().getPeriods();
        if (candidate.isChanged() || candidate.getPeriods().size() != freed.size()) {
            return;
        }

        // REQUIRED is a movement-only placeholder, excluded from future priority scoring.
        AffectedLesson source = new AffectedLesson(candidate.getLesson(), candidate.getOriginalDate(),
                LessonPriority.REQUIRED);
        ChangeItem move = ChangeItem.move(source, cancellation.getOriginalDate(), candidate.getRoom(),
                freed.getFirst());
        Proposal compacted = new Proposal(UUID.randomUUID().toString(), fallback.getDate(),
                List.of(cancellation, move));
        if (!validator.validate(compacted).isValid()) {
            return;
        }

        // The destination lies strictly inside the remaining day, so neither end can extend.
        List<ScheduledLesson> day = new ArrayList<>(remaining);
        day.remove(candidate);
        day.add(new ScheduledLesson(move));
        if (internalGaps(occupiedPeriods(day)) < gaps) {
            results.add(compacted);
        }
    }
}
