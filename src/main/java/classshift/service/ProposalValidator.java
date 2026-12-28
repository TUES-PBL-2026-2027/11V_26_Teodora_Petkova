package classshift.service;

import classshift.model.*;
import classshift.strategy.SchedulingStrategy;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public class ProposalValidator {
    private final TimetableService timetable;
    private final AvailabilityService availability;
    private final Clock clock;

    public ProposalValidator(TimetableService timetable, AvailabilityService availability) {
        this(timetable, availability, Clock.systemDefaultZone());
    }

    public ProposalValidator(TimetableService timetable, AvailabilityService availability, Clock clock) {
        this.timetable = timetable;
        this.availability = availability;
        this.clock = clock;
    }

    public ValidationResult validate(Proposal proposal) {
        return validate(proposal, false);
    }

    /** Recheck the latest timetable and absences, including the eligibility of every lesson date. */
    public ValidationResult validateForApproval(Proposal proposal) {
        return validate(proposal, true);
    }

    private ValidationResult validate(Proposal proposal, boolean forApproval) {
        if (proposal.getStatus() != ProposalStatus.PENDING) {
            return new ValidationResult(List.of("Only pending proposals can be validated."));
        }

        List<String> errors = new ArrayList<>();
        Set<LocalDate> dates = new TreeSet<>();
        for (ChangeItem change : proposal.getChanges()) {
            dates.add(change.getOriginalDate());
            if (change.getType() != ChangeType.CANCEL) {
                dates.add(change.getProposedDate());
            }
        }

        if (forApproval) {
            LocalDate today = LocalDate.now(clock);
            for (LocalDate date : dates) {
                if (!SchedulingStrategy.isTeachingDate(date, today)) {
                    String reason = date.isBefore(today) ? "in the past" : "on a weekend";
                    errors.add("Cannot approve changes for " + date + ": the lesson date is " + reason + ".");
                }
            }
            if (!errors.isEmpty()) {
                return new ValidationResult(errors);
            }
        }

        Map<LocalDate, List<ScheduledLesson>> days = new HashMap<>();
        for (LocalDate date : dates) {
            try {
                days.put(date, new ArrayList<>(timetable.getTimetable(date)));
            } catch (TimetableService.ConflictingApprovalsException conflict) {
                errors.add("Cannot validate " + date + ". " + conflict.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            return new ValidationResult(errors);
        }

        Set<String> targets = new HashSet<>();
        for (ChangeItem change : proposal.getChanges()) {
            String key = occurrence(change.getLesson(), change.getOriginalDate());
            if (!targets.add(key)) {
                errors.add("Multiple changes target " + key + ".");
            }
            AffectedLesson affected = new AffectedLesson(change.getLesson(), change.getOriginalDate(),
                    change.getPriority());
            if (!timetable.isUnchanged(affected, days.get(change.getOriginalDate()))) {
                errors.add("Missing or changed lesson " + key + ".");
            }
            if (change.getType() == ChangeType.CANCEL && change.getPriority() == LessonPriority.REQUIRED) {
                errors.add("Cannot cancel required lesson " + key + ".");
            }
        }
        if (!errors.isEmpty()) {
            Collections.sort(errors);
            return new ValidationResult(errors);
        }

        // Free every source slot before placing any destination, including cross-date swaps.
        for (List<ScheduledLesson> day : days.values()) {
            for (int i = day.size() - 1; i >= 0; i--) {
                ScheduledLesson lesson = day.get(i);
                if (targets.contains(occurrence(lesson.getLesson(), lesson.getOriginalDate()))) {
                    day.remove(i);
                }
            }
        }

        for (LocalDate date : dates) {
            List<ScheduledLesson> day = days.get(date);
            int firstNew = day.size();
            for (ChangeItem change : proposal.getChanges()) {
                if (date.equals(change.getProposedDate())) {
                    day.add(new ScheduledLesson(change));
                }
            }
            validateDay(date, day, firstNew, errors);
        }
        Collections.sort(errors);
        return new ValidationResult(errors);
    }

    private String occurrence(Lesson lesson, LocalDate originalDate) {
        return lesson.getId() + " on " + originalDate;
    }

    private void validateDay(LocalDate date, List<ScheduledLesson> day, int firstNew, List<String> errors) {
        if (firstNew == day.size()) {
            return;
        }
        for (int i = firstNew; i < day.size(); i++) {
            ScheduledLesson proposed = day.get(i);
            String key = occurrence(proposed.getLesson(), proposed.getOriginalDate());
            if (!validPeriods(proposed)) {
                errors.add("Invalid duration or periods for " + key + ".");
            }
            Teacher teacher = proposed.getTeacher();
            if (!availability.isWithinWorkingHours(teacher, date, proposed.getPeriods())) {
                errors.add("Teacher " + teacher.getName() + " is outside configured working hours on "
                        + date + " for lesson " + key + ".");
            }
            if (availability.isTeacherAbsent(teacher, date, proposed.getPeriods())) {
                errors.add("Teacher " + teacher.getName() + " is absent on " + date + " for lesson " + key + ".");
            }
            // Earlier entries include all retained lessons and the preceding proposals.
            // Each pair involving a new lesson is checked exactly once.
            for (int j = 0; j < i; j++) {
                checkConflict(proposed, day.get(j), errors);
            }
        }
    }

    private boolean validPeriods(ScheduledLesson scheduled) {
        List<Period> periods = scheduled.getPeriods();
        if (periods.size() != scheduled.getLesson().getPeriods().size()) {
            return false;
        }
        for (int i = 0; i < periods.size(); i++) {
            int number = periods.get(i).getNumber();
            if (number < 1 || number > 8 || number != periods.get(0).getNumber() + i) {
                return false;
            }
        }
        return true;
    }

    private void checkConflict(ScheduledLesson a, ScheduledLesson b, List<String> errors) {
        if (!AvailabilityService.overlaps(a.getPeriods(), b.getPeriods())) {
            return;
        }
        String first = occurrence(a.getLesson(), a.getOriginalDate());
        String second = occurrence(b.getLesson(), b.getOriginalDate());
        String pair = first.compareTo(second) < 0 ? first + " and " + second : second + " and " + first;
        String detail = " conflict on " + a.getDate() + " between " + pair + ".";
        if (a.getTeacher().equals(b.getTeacher())) {
            errors.add("Teacher" + detail);
        }
        if (a.getRoom().equals(b.getRoom())) {
            errors.add("Room" + detail);
        }
        if (a.getLesson().getSchoolClass().equals(b.getLesson().getSchoolClass())) {
            errors.add("School class" + detail);
        }
    }
}
