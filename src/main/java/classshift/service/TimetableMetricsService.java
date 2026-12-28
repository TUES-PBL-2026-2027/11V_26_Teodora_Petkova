package classshift.service;

import classshift.model.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

public class TimetableMetricsService {
    private final TimetableService timetable;
    private final ProposalValidator validator;

    public TimetableMetricsService(TimetableService timetable, ProposalValidator validator) {
        this.timetable = timetable;
        this.validator = validator;
    }

    /** The supplied occurrences should belong to one class and one day. */
    public static TimetableMetrics calculate(Collection<ScheduledLesson> lessons) {
        TreeSet<Period> occupied = new TreeSet<>();
        for (ScheduledLesson lesson : lessons) {
            occupied.addAll(lesson.getPeriods());
        }
        if (occupied.isEmpty()) {
            return new TimetableMetrics(0, 0, 0, 0);
        }
        return new TimetableMetrics(lessons.size(), occupied.size(),
                occupied.first().getNumber(), occupied.last().getNumber());
    }

    public TimetableMetrics calculate(SchoolClass schoolClass, LocalDate date) {
        return calculate(classLessons(timetable.getTimetable(date), schoolClass));
    }

    public TimetableMetrics calculateAfter(SchoolClass schoolClass, LocalDate date, Proposal proposal) {
        requireValid(proposal);
        List<ScheduledLesson> day = simulate(timetable.getTimetable(date), date, proposal);
        return calculate(classLessons(day, schoolClass));
    }

    /** Returns one comparison per affected class and date, ordered by date and class ID. */
    public List<TimetableMetricsChange> compare(Proposal proposal) {
        requireValid(proposal);
        return compareValidated(proposal);
    }

    // Package callers must validate the proposal before simulating it.
    List<TimetableMetricsChange> compareValidated(Proposal proposal) {
        TreeSet<LocalDate> dates = new TreeSet<>();
        for (ChangeItem change : proposal.getChanges()) {
            dates.add(change.getOriginalDate());
            if (change.getType() != ChangeType.CANCEL) {
                dates.add(change.getProposedDate());
            }
        }

        List<TimetableMetricsChange> results = new ArrayList<>();
        for (LocalDate date : dates) {
            List<ScheduledLesson> before = timetable.getTimetable(date);
            List<ScheduledLesson> after = simulate(before, date, proposal);
            for (SchoolClass schoolClass : affectedClasses(proposal, date)) {
                results.add(new TimetableMetricsChange(schoolClass, date,
                        calculate(classLessons(before, schoolClass)),
                        calculate(classLessons(after, schoolClass))));
            }
        }
        return results;
    }

    private Collection<SchoolClass> affectedClasses(Proposal proposal, LocalDate date) {
        Map<String, SchoolClass> classes = new TreeMap<>();
        for (ChangeItem change : proposal.getChanges()) {
            if (date.equals(change.getOriginalDate()) || date.equals(change.getProposedDate())) {
                SchoolClass schoolClass = change.getLesson().getSchoolClass();
                classes.put(schoolClass.getId(), schoolClass);
            }
        }
        return classes.values();
    }

    private List<ScheduledLesson> classLessons(List<ScheduledLesson> day, SchoolClass schoolClass) {
        List<ScheduledLesson> result = new ArrayList<>();
        for (ScheduledLesson lesson : day) {
            if (lesson.getLesson().getSchoolClass().equals(schoolClass)) {
                result.add(lesson);
            }
        }
        return result;
    }

    private List<ScheduledLesson> simulate(List<ScheduledLesson> before, LocalDate date, Proposal proposal) {
        List<ScheduledLesson> after = new ArrayList<>(before);
        // Remove all sources before placing destinations, including both sides of a swap.
        for (ChangeItem change : proposal.getChanges()) {
            for (int i = after.size() - 1; i >= 0; i--) {
                ScheduledLesson lesson = after.get(i);
                if (lesson.getLesson().equals(change.getLesson())
                        && lesson.getOriginalDate().equals(change.getOriginalDate())) {
                    after.remove(i);
                }
            }
        }
        for (ChangeItem change : proposal.getChanges()) {
            // A cancellation has no destination date.
            if (date.equals(change.getProposedDate())) {
                after.add(new ScheduledLesson(change));
            }
        }
        return after;
    }

    private void requireValid(Proposal proposal) {
        ValidationResult result = validator.validate(proposal);
        if (!result.isValid()) {
            throw new IllegalArgumentException(String.join(" ", result.getErrors()));
        }
    }
}
