package classshift;

import classshift.database.ConnectionFactory;
import classshift.repository.*;
import classshift.repository.jdbc.*;
import classshift.service.*;
import classshift.strategy.CancellationStrategy;
import classshift.strategy.SubstitutionStrategy;
import classshift.strategy.SwapStrategy;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

/** One set of repositories and services for a PostgreSQL-backed application. */
public final class JdbcApplication {
    private final TeacherRepository teachers;
    private final SubjectRepository subjects;
    private final SchoolClassRepository schoolClasses;
    private final RoomRepository rooms;
    private final StudentRepository students;
    private final TeacherAvailabilityRepository workingHours;
    private final LessonRepository lessons;
    private final AbsenceRepository absences;
    private final ProposalRepository proposals;
    private final NotificationRepository notifications;
    private final TimetableService timetable;
    private final AffectedLessonService affectedLessons;
    private final ProposalGenerator generator;
    private final ProposalRankingService ranking;
    private final NotificationService notificationService;
    private final ProposalApprovalService approval;

    public JdbcApplication(ConnectionFactory connections, Clock clock) {
        Objects.requireNonNull(clock, "clock");
        teachers = new JdbcTeacherRepository(connections);
        subjects = new JdbcSubjectRepository(connections);
        schoolClasses = new JdbcSchoolClassRepository(connections);
        rooms = new JdbcRoomRepository(connections);
        students = new JdbcStudentRepository(connections);
        workingHours = new JdbcTeacherAvailabilityRepository(connections);
        lessons = new JdbcLessonRepository(connections);
        absences = new JdbcAbsenceRepository(connections);
        proposals = new JdbcProposalRepository(connections);
        notifications = new JdbcNotificationRepository(connections);

        timetable = new TimetableService(lessons, proposals);
        affectedLessons = new AffectedLessonService(timetable);
        AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
        ProposalValidator validator = new ProposalValidator(timetable, availability, clock);
        generator = new ProposalGenerator(List.of(
                new SubstitutionStrategy(teachers, timetable, availability, clock),
                new SwapStrategy(timetable, validator, clock),
                new CancellationStrategy(timetable, validator, clock)), validator, clock);
        TimetableMetricsService metrics = new TimetableMetricsService(timetable, validator);
        ranking = new ProposalRankingService(new ProposalScoringService(metrics, validator));
        notificationService = new NotificationService(proposals, students, notifications);
        approval = new ProposalApprovalService(proposals, validator, notificationService);
    }

    public TeacherRepository getTeachers() {
        return teachers;
    }

    public SubjectRepository getSubjects() {
        return subjects;
    }

    public SchoolClassRepository getSchoolClasses() {
        return schoolClasses;
    }

    public RoomRepository getRooms() {
        return rooms;
    }

    public StudentRepository getStudents() {
        return students;
    }

    public TeacherAvailabilityRepository getWorkingHours() {
        return workingHours;
    }

    public LessonRepository getLessons() {
        return lessons;
    }

    public AbsenceRepository getAbsences() {
        return absences;
    }

    public ProposalRepository getProposals() {
        return proposals;
    }

    public NotificationRepository getNotifications() {
        return notifications;
    }

    public TimetableService getTimetable() {
        return timetable;
    }

    public AffectedLessonService getAffectedLessons() {
        return affectedLessons;
    }

    public ProposalGenerator getGenerator() {
        return generator;
    }

    public ProposalRankingService getRanking() {
        return ranking;
    }

    public NotificationService getNotificationService() {
        return notificationService;
    }

    public ProposalApprovalService getApproval() {
        return approval;
    }
}
