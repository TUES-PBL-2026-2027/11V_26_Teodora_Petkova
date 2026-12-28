package classshift.service;

import classshift.model.*;
import classshift.repository.AbsenceRepository;
import classshift.repository.TeacherAvailabilityRepository;

import java.time.LocalDate;
import java.util.List;

public class AvailabilityService {
    private final TimetableService timetable;
    private final AbsenceRepository absences;
    private final TeacherAvailabilityRepository workingHours;

    public AvailabilityService(TimetableService timetable, AbsenceRepository absences,
                               TeacherAvailabilityRepository workingHours) {
        this.timetable = timetable;
        this.absences = absences;
        this.workingHours = workingHours;
    }

    static boolean overlaps(List<Period> first, List<Period> second) {
        for (Period a : first) {
            for (Period b : second) {
                if (a.equals(b)) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isTeacherAvailable(Teacher teacher, LocalDate date, List<Period> periods) {
        return isTeacherAvailable(teacher, date, periods, null);
    }

    public boolean isTeacherAvailable(Teacher teacher, LocalDate date, List<Period> periods,
                                      AffectedLesson excluded) {
        if (!isWithinWorkingHours(teacher, date, periods) || isTeacherAbsent(teacher, date, periods)) {
            return false;
        }
        for (ScheduledLesson scheduled : timetable.getTimetable(date)) {
            if (!scheduled.matches(excluded) && scheduled.getTeacher().equals(teacher)
                    && overlaps(periods, scheduled.getPeriods())) {
                return false;
            }
        }
        return true;
    }

    // Coordinated proposals check lesson conflicts on their simulated timetable.
    boolean isWithinWorkingHours(Teacher teacher, LocalDate date, List<Period> periods) {
        TeacherAvailability entry = workingHours.findByTeacherAndDayOfWeek(teacher, date.getDayOfWeek());
        return entry != null && !periods.isEmpty() && entry.getAvailablePeriods().containsAll(periods);
    }

    boolean isTeacherAbsent(Teacher teacher, LocalDate date, List<Period> periods) {
        for (Absence absence : absences.findByDate(date)) {
            if (absence.getTeacher().equals(teacher) && overlaps(periods, absence.getPeriods())) {
                return true;
            }
        }
        return false;
    }

    public boolean isRoomAvailable(Room room, LocalDate date, List<Period> periods) {
        return isRoomAvailable(room, date, periods, null);
    }

    public boolean isRoomAvailable(Room room, LocalDate date, List<Period> periods,
                                   AffectedLesson excluded) {
        for (ScheduledLesson scheduled : timetable.getTimetable(date)) {
            if (!scheduled.matches(excluded) && scheduled.getRoom().equals(room)
                    && overlaps(periods, scheduled.getPeriods())) {
                return false;
            }
        }
        return true;
    }

    public boolean isSchoolClassAvailable(SchoolClass group, LocalDate date, List<Period> periods) {
        return isSchoolClassAvailable(group, date, periods, null);
    }

    public boolean isSchoolClassAvailable(SchoolClass group, LocalDate date, List<Period> periods,
                                          AffectedLesson excluded) {
        for (ScheduledLesson scheduled : timetable.getTimetable(date)) {
            if (!scheduled.matches(excluded) && scheduled.getLesson().getSchoolClass().equals(group)
                    && overlaps(periods, scheduled.getPeriods())) {
                return false;
            }
        }
        return true;
    }
}
