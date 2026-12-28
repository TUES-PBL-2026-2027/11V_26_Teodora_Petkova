package classshift.strategy;

import classshift.model.*;
import classshift.repository.TeacherRepository;
import classshift.service.AvailabilityService;
import classshift.service.TimetableService;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SubstitutionStrategy implements SchedulingStrategy {
    private final Clock clock;
    private final TeacherRepository teachers;
    private final TimetableService timetable;
    private final AvailabilityService availability;

    public SubstitutionStrategy(TeacherRepository teachers, TimetableService timetable,
                                AvailabilityService availability) {
        this(teachers, timetable, availability, Clock.systemDefaultZone());
    }

    public SubstitutionStrategy(TeacherRepository teachers, TimetableService timetable,
                                AvailabilityService availability, Clock clock) {
        this.clock = clock;
        this.teachers = teachers;
        this.timetable = timetable;
        this.availability = availability;
    }

    @Override
    public List<Proposal> generateProposals(AffectedLesson affected) {
        List<Proposal> result = new ArrayList<>();
        Lesson lesson = affected.getLesson();
        LocalDate date = affected.getOriginalDate();
        List<Period> periods = lesson.getPeriods();

        LocalDate today = LocalDate.now(clock);
        if (!SchedulingStrategy.isTeachingDate(date, today) || !timetable.isUnchanged(affected)
                || !availability.isRoomAvailable(lesson.getRoom(), date, periods, affected)
                || !availability.isSchoolClassAvailable(lesson.getSchoolClass(), date, periods, affected)) {
            return result;
        }

        for (Teacher candidate : teachers.findAll()) {
            if (candidate.equals(lesson.getTeacher())
                    || !availability.isTeacherAvailable(candidate, date, periods)) {
                continue;
            }
            ChangeItem change = ChangeItem.substitute(affected, candidate, date, lesson.getRoom(), periods.get(0));
            result.add(new Proposal(UUID.randomUUID().toString(), today, List.of(change)));
        }
        return result;
    }
}
