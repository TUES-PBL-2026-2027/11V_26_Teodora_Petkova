package classshift.service;

import classshift.model.*;
import classshift.repository.LessonRepository;
import classshift.repository.ProposalRepository;

import java.util.ArrayList;
import java.util.List;

public class AffectedLessonService {
    private final TimetableService timetable;

    public AffectedLessonService(LessonRepository lessons, ProposalRepository proposals) {
        this(new TimetableService(lessons, proposals));
    }

    public AffectedLessonService(TimetableService timetable) {
        this.timetable = timetable;
    }

    public List<ScheduledLesson> findAffectedLessons(Absence absence) {
        List<ScheduledLesson> result = new ArrayList<>();
        for (ScheduledLesson scheduled : timetable.getTimetable(absence.getDate())) {
            if (scheduled.getTeacher().equals(absence.getTeacher())
                    && AvailabilityService.overlaps(scheduled.getPeriods(), absence.getPeriods())) {
                result.add(scheduled);
            }
        }
        return result;
    }

    public AffectedLesson assignPriority(ScheduledLesson scheduled, LessonPriority priority) {
        return new AffectedLesson(scheduled.getLesson(), scheduled.getOriginalDate(), priority);
    }
}
