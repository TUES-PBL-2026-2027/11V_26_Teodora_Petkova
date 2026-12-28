package classshift.service;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NotificationServiceTest {
    private static class FailingRepository extends InMemoryNotificationRepository {
        private boolean failOnce = true;

        @Override
        public void save(Notification notification) {
            if (failOnce && findAll().size() == 1) {
                failOnce = false;
                throw new IllegalStateException("Second notification could not be saved");
            }
            super.save(notification);
        }
    }

    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate tuesday = monday.plusDays(1);
    private final ZoneId zone = ZoneId.of("Europe/Sofia");
    private final Clock clock = Clock.fixed(monday.atStartOfDay(zone).toInstant(), zone);
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final SchoolClass other = new SchoolClass("C2", "11A");
    private final Student ana = new Student("ana@school.bg", group);
    private final Student ivan = new Student("ivan@school.bg", group);
    private final Student elena = new Student("elena@school.bg", other);
    private final Room room = new Room("R1", "201");
    private final Room lab = new Room("R2", "305");
    private final Teacher substitute = new Teacher("T1", "Мария Петрова");
    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryStudentRepository students = new InMemoryStudentRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final InMemoryNotificationRepository notifications = new InMemoryNotificationRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability, clock);
    private final NotificationService service = new NotificationService(proposals, students, notifications);
    private final ProposalApprovalService approval = new ProposalApprovalService(proposals, validator, service);
    private final Period third = new Period(3);
    private final List<Period> middle = List.of(third, new Period(4));
    private AffectedLesson math;

    private AffectedLesson add(String name, SchoolClass schoolClass, LocalDate date, List<Period> periods) {
        Lesson lesson = new Lesson(name, date.getDayOfWeek(), new Teacher("T" + name, name),
                new Subject("S" + name, name), schoolClass, room, periods);
        WorkingWeek.configure(workingHours, lesson.getTeacher());
        lessons.save(lesson);
        return new AffectedLesson(lesson, date, LessonPriority.PREFERRED);
    }

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, substitute);
        math = add("Математика", group, monday, middle);
        students.save(ana);
        students.save(ivan);
        students.save(elena);
    }

    private Proposal approve(ChangeItem... changes) {
        approval.savePending(new Proposal("P1", monday, List.of(changes)));
        return approval.approve("P1");
    }

    private String message(Student student) {
        List<Notification> forStudent = notifications.findByStudent(student);
        assertEquals(1, forStudent.size());
        return service.buildMessage(forStudent.getFirst());
    }

    @Test
    void approvalGeneratesOnePendingSubstitutionNoticePerAffectedStudent() {
        Proposal approved = approve(ChangeItem.substitute(math, substitute, monday, lab, third));
        List<Notification> saved = notifications.findByProposal(approved);
        assertEquals(2, saved.size());
        assertNotEquals(saved.getFirst().getId(), saved.getLast().getId());
        for (Notification notification : saved) {
            assertEquals(NotificationStatus.PENDING, notification.getStatus());
            assertEquals(ProposalStatus.APPROVED, notification.getProposal().getStatus());
        }
        assertTrue(notifications.findByStudent(elena).isEmpty());
        assertEquals("Математика (11.01.2027, часове 3–4) — заместващ учител Мария Петрова, стая 305.",
                message(ana));
        assertEquals(message(ana), message(ivan));
    }

    @Test
    void swapIncludesBothOriginalAndDestinationSlotsInOneMessage() {
        AffectedLesson history = add("История", group, tuesday, List.of(new Period(7), new Period(8)));
        approve(ChangeItem.move(math, tuesday, lab, new Period(7)), ChangeItem.move(history, monday, room, third));
        assertEquals(2, notifications.findAll().size());
        String text = message(ana);
        assertTrue(text.contains("Математика (11.01.2027, часове 3–4) се премества на 12.01.2027, часове 7–8, стая 305."));
        assertTrue(text.contains("История (12.01.2027, часове 7–8) се премества на 11.01.2027, часове 3–4, стая 201."));
    }

    @Test
    void cancellationHasNoDestination() {
        approve(ChangeItem.cancel(math));
        assertEquals("Математика (11.01.2027, часове 3–4) отпада.", message(ivan));
    }

    @Test
    void compactionCombinesCancellationAndMoveWithoutDuplicatesOnRetry() {
        add("Биология", group, monday, List.of(new Period(1), new Period(2)));
        AffectedLesson history = add("История", group, monday, List.of(new Period(5), new Period(6)));
        approve(ChangeItem.cancel(math), ChangeItem.move(history, monday, room, third));
        List<Notification> before = notifications.findAll();
        assertEquals(2, before.size());
        assertTrue(service.generatePending("P1").isEmpty());
        assertEquals(before, notifications.findAll());
        assertEquals("Математика (11.01.2027, часове 3–4) отпада.\n"
                + "История (11.01.2027, часове 5–6) се премества на 11.01.2027, часове 3–4, стая 201.",
                message(ana));
    }

    @Test
    void eachClassReceivesOnlyItsOwnChanges() {
        AffectedLesson art = add("Рисуване", other, monday, List.of(new Period(1)));
        approve(ChangeItem.cancel(math), ChangeItem.cancel(art));
        assertEquals(3, notifications.findAll().size());
        assertEquals("Рисуване (11.01.2027, час 1) отпада.", message(elena));
        assertEquals("Математика (11.01.2027, часове 3–4) отпада.", message(ana));
    }

    @Test
    void classWithoutStudentsProducesNoNotifications() {
        SchoolClass empty = new SchoolClass("C3", "12A");
        approve(ChangeItem.cancel(add("Физика", empty, tuesday, middle)));
        assertTrue(notifications.findAll().isEmpty());
        assertTrue(service.generatePending("P1").isEmpty());
    }

    @Test
    void pendingAndRejectedProposalsProduceNothing() {
        approval.savePending(new Proposal("P1", monday, List.of(ChangeItem.cancel(math))));
        assertTrue(service.generatePending("P1").isEmpty());
        approval.reject("P1");
        assertTrue(service.generatePending("P1").isEmpty());
        assertTrue(notifications.findAll().isEmpty());
    }

    @Test
    void failedApprovalDoesNotGenerateNotifications() {
        ChangeItem cover = ChangeItem.substitute(math, substitute, monday, room, third);
        approval.savePending(new Proposal("P1", monday, List.of(cover)));
        absences.save(new Absence("A1", substitute, monday, middle));
        try {
            approval.approve("P1");
            fail("Expected validation failure");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("absent"));
        }
        assertEquals(ProposalStatus.PENDING, proposals.findById("P1").getStatus());
        assertTrue(notifications.findAll().isEmpty());
    }

    @Test
    void differentApprovedProposalsCanNotifyTheSameStudent() {
        approve(ChangeItem.cancel(math));
        AffectedLesson nextWeek = new AffectedLesson(math.getLesson(), monday.plusWeeks(1), LessonPriority.OPTIONAL);
        approval.savePending(new Proposal("P2", monday, List.of(ChangeItem.cancel(nextWeek))));
        approval.approve("P2");
        assertEquals(2, notifications.findByStudent(ana).size());
        assertEquals(4, notifications.findAll().size());
    }

    @Test
    void partialFailureKeepsApprovalAndRetrySavesOnlyMissingNotification() {
        FailingRepository storage = new FailingRepository();
        NotificationService retryable = new NotificationService(proposals, students, storage);
        ProposalApprovalService reviewer = new ProposalApprovalService(proposals, validator, retryable);
        reviewer.savePending(new Proposal("P1", monday, List.of(ChangeItem.cancel(math))));
        Proposal approved = reviewer.approve("P1");
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());
        assertEquals(ProposalStatus.APPROVED, proposals.findById("P1").getStatus());
        assertTrue(timetable.getTimetable(monday).isEmpty());
        assertEquals(1, storage.findAll().size());
        Notification first = storage.findByStudent(ana).getFirst();

        List<Notification> retried = retryable.generatePending("P1");
        assertEquals(1, retried.size());
        assertEquals(ivan, retried.getFirst().getStudent());
        assertEquals(NotificationStatus.PENDING, retried.getFirst().getStatus());
        assertSame(first, storage.findByStudent(ana).getFirst());
        assertTrue(retryable.generatePending("P1").isEmpty());
        assertEquals(2, storage.findAll().size());
    }
}
