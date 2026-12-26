package classshift.repository;

import classshift.model.*;
import classshift.repository.memory.*;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryRepositoryTest {
    private Teacher teacher = new Teacher("T1", "Maria");
    private Teacher colleague = new Teacher("T2", "Ivan");
    private Subject subject = new Subject("S1", "Math");
    private SchoolClass group = new SchoolClass("C1", "11V");
    private SchoolClass otherGroup = new SchoolClass("C2", "11A");
    private Room room = new Room("R1", "201");
    private Room lab = new Room("R2", "Lab");
    private LocalDate monday = LocalDate.of(2026, 10, 5);
    private List<Period> periods = List.of(new Period(1), new Period(2));
    private Lesson lesson = new Lesson("L1", DayOfWeek.MONDAY, teacher, subject, group, room, periods);
    private Absence absence = new Absence("A1", teacher, monday, periods);
    private Student student = new Student("a@school.bg", group);
    private Student classmate = new Student("b@school.bg", group);
    private AffectedLesson affected = new AffectedLesson(lesson, monday, LessonPriority.PREFERRED);
    private ChangeItem move = ChangeItem.move(affected, monday.plusDays(1), lab, new Period(5));
    private Proposal proposal = new Proposal("P1", monday.minusDays(1), List.of(move));
    private Notification notification = new Notification("N1", proposal, student);

    @Test
    void savesAndReplacesTeacherById() {
        TeacherRepository repository = new InMemoryTeacherRepository();
        assertNull(repository.findById("T1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(teacher);
        assertSame(teacher, repository.findById("T1"));
        Teacher updated = new Teacher("T1", "Maria Ivanova");
        repository.save(updated);
        assertSame(updated, repository.findById("T1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesSubjectById() {
        SubjectRepository repository = new InMemorySubjectRepository();
        assertNull(repository.findById("S1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(subject);
        assertSame(subject, repository.findById("S1"));
        Subject updated = new Subject("S1", "Mathematics");
        repository.save(updated);
        assertSame(updated, repository.findById("S1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesSchoolClassById() {
        SchoolClassRepository repository = new InMemorySchoolClassRepository();
        assertNull(repository.findById("C1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(group);
        assertSame(group, repository.findById("C1"));
        SchoolClass updated = new SchoolClass("C1", "12V");
        repository.save(updated);
        assertSame(updated, repository.findById("C1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesRoomById() {
        RoomRepository repository = new InMemoryRoomRepository();
        assertNull(repository.findById("R1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(room);
        assertSame(room, repository.findById("R1"));
        Room updated = new Room("R1", "202");
        repository.save(updated);
        assertSame(updated, repository.findById("R1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesLessonById() {
        LessonRepository repository = new InMemoryLessonRepository();
        assertNull(repository.findById("L1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(lesson);
        assertSame(lesson, repository.findById("L1"));
        Lesson updated = new Lesson("L1", DayOfWeek.FRIDAY, colleague, subject, group, lab, periods);
        repository.save(updated);
        assertSame(updated, repository.findById("L1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesAbsenceById() {
        AbsenceRepository repository = new InMemoryAbsenceRepository();
        assertNull(repository.findById("A1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(absence);
        assertSame(absence, repository.findById("A1"));
        Absence updated = new Absence("A1", colleague, monday, periods);
        repository.save(updated);
        assertSame(updated, repository.findById("A1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesProposalById() {
        ProposalRepository repository = new InMemoryProposalRepository();
        assertNull(repository.findById("P1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(proposal);
        assertSame(proposal, repository.findById("P1"));
        Proposal updated = new Proposal("P1", monday, List.of(ChangeItem.cancel(affected)));
        repository.save(updated);
        assertSame(updated, repository.findById("P1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesStudentByEmail() {
        StudentRepository repository = new InMemoryStudentRepository();
        assertNull(repository.findByEmail("a@school.bg"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(student);
        assertSame(student, repository.findByEmail("a@school.bg"));
        Student updated = new Student("a@school.bg", otherGroup);
        repository.save(updated);
        assertSame(updated, repository.findByEmail("a@school.bg"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void savesAndReplacesNotificationById() {
        NotificationRepository repository = new InMemoryNotificationRepository();
        assertNull(repository.findById("N1"));
        assertTrue(repository.findAll().isEmpty());

        repository.save(notification);
        assertSame(notification, repository.findById("N1"));
        Notification updated = new Notification("N1", proposal, classmate);
        repository.save(updated);
        assertSame(updated, repository.findById("N1"));
        assertEquals(1, repository.findAll().size());
        assertSame(updated, repository.findAll().get(0));
    }

    @Test
    void filtersLessonsByIndependentCriteriaInInsertionOrder() {
        LessonRepository lessons = new InMemoryLessonRepository();
        Lesson tuesday = new Lesson("L2", DayOfWeek.TUESDAY, teacher, subject, otherGroup, lab, periods);
        Lesson parallel = new Lesson("L3", DayOfWeek.MONDAY, colleague, subject, otherGroup, lab, periods);
        Lesson friday = new Lesson("L4", DayOfWeek.FRIDAY, colleague, subject, group, lab, periods);
        lessons.save(tuesday);
        lessons.save(lesson);
        lessons.save(parallel);
        lessons.save(friday);

        assertEquals(List.of(lesson, parallel), lessons.findByDayOfWeek(DayOfWeek.MONDAY));
        assertEquals(List.of(tuesday, lesson), lessons.findByTeacher(new Teacher("T1", "Maria Ivanova")));
        assertEquals(List.of(lesson, friday), lessons.findBySchoolClass(new SchoolClass("C1", "11V")));
        assertEquals(List.of(lesson), lessons.findByRoom(new Room("R1", "Renamed")));
        assertTrue(lessons.findByDayOfWeek(DayOfWeek.SUNDAY).isEmpty());
    }

    @Test
    void filtersAbsencesByDateAndTeacher() {
        AbsenceRepository absences = new InMemoryAbsenceRepository();
        Absence later = new Absence("A2", teacher, monday.plusWeeks(1), periods);
        Absence sameDay = new Absence("A3", colleague, monday, periods);
        absences.save(absence);
        absences.save(later);
        absences.save(sameDay);

        assertEquals(List.of(absence, sameDay), absences.findByDate(monday));
        assertEquals(List.of(absence, later), absences.findByTeacher(new Teacher("T1", "Maria")));
        assertTrue(absences.findByDate(monday.plusDays(1)).isEmpty());
    }

    @Test
    void filtersProposalsByStatusAndCreationDateOnly() {
        ProposalRepository proposals = new InMemoryProposalRepository();
        Proposal rejected = new Proposal("P2", monday, List.of(ChangeItem.cancel(affected)));
        rejected.reject();
        proposals.save(proposal);
        proposals.save(rejected);

        assertEquals(List.of(proposal), proposals.findByStatus(ProposalStatus.PENDING));
        assertEquals(List.of(rejected), proposals.findByStatus(ProposalStatus.REJECTED));
        assertTrue(proposals.findByStatus(ProposalStatus.APPROVED).isEmpty());
        assertEquals(List.of(rejected), proposals.findByCreationDate(monday));
        assertEquals(List.of(proposal), proposals.findByCreationDate(monday.minusDays(1)));
        assertTrue(proposals.findByCreationDate(move.getProposedDate()).isEmpty());
    }

    @Test
    void filtersStudentsByClassAfterTransfer() {
        StudentRepository students = new InMemoryStudentRepository();
        students.save(student);
        students.save(classmate);
        assertEquals(List.of(student, classmate), students.findBySchoolClass(new SchoolClass("C1", "11V")));

        Student transferred = new Student(student.getSchoolEmail(), otherGroup);
        students.save(transferred);
        assertEquals(List.of(classmate), students.findBySchoolClass(group));
        assertEquals(List.of(transferred), students.findBySchoolClass(otherGroup));
        assertEquals(List.of(transferred, classmate), students.findAll());
    }

    @Test
    void filtersNotificationsByStudentProposalAndStatus() {
        NotificationRepository notifications = new InMemoryNotificationRepository();
        Proposal another = new Proposal("P2", monday, List.of(ChangeItem.cancel(affected)));
        Notification sent = new Notification("N2", proposal, classmate);
        Notification failed = new Notification("N3", another, student);
        sent.markAsSent();
        failed.markAsFailed();
        notifications.save(notification);
        notifications.save(sent);
        notifications.save(failed);

        assertEquals(List.of(notification, failed), notifications.findByStudent(new Student("a@school.bg", otherGroup)));
        Proposal sameId = new Proposal("P1", monday, List.of(move));
        assertEquals(List.of(notification, sent), notifications.findByProposal(sameId));
        assertEquals(List.of(notification), notifications.findByStatus(NotificationStatus.PENDING));
        assertEquals(List.of(sent), notifications.findByStatus(NotificationStatus.SENT));
        assertEquals(List.of(failed), notifications.findByStatus(NotificationStatus.FAILED));
    }

    @Test
    void queryListsAndRepositoryInstancesAreIndependent() {
        LessonRepository first = new InMemoryLessonRepository();
        LessonRepository second = new InMemoryLessonRepository();
        first.save(lesson);
        first.findAll().clear();
        first.findByTeacher(teacher).clear();

        assertEquals(List.of(lesson), first.findAll());
        assertEquals(List.of(lesson), first.findByTeacher(teacher));
        assertTrue(second.findAll().isEmpty());
        assertNull(second.findById("L1"));
    }

    @Test
    void savingApprovedProposalDoesNotApplyChangesToWeeklyLessons() {
        LessonRepository lessons = new InMemoryLessonRepository();
        ProposalRepository proposals = new InMemoryProposalRepository();
        lessons.save(lesson);
        proposal.approve();
        proposals.save(proposal);

        assertEquals(List.of(proposal), proposals.findByStatus(ProposalStatus.APPROVED));
        assertSame(lesson, lessons.findById("L1"));
        assertEquals(List.of(lesson), lessons.findByDayOfWeek(DayOfWeek.MONDAY));
        assertTrue(lessons.findByDayOfWeek(DayOfWeek.TUESDAY).isEmpty());
        assertEquals(periods, lesson.getPeriods());
        assertSame(room, lesson.getRoom());
    }

    @Test
    void allRepositoriesRejectNullEntities() {
        try {
            new InMemoryTeacherRepository().save(null);
            fail("Expected a null Teacher to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemorySubjectRepository().save(null);
            fail("Expected a null Subject to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemorySchoolClassRepository().save(null);
            fail("Expected a null SchoolClass to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemoryRoomRepository().save(null);
            fail("Expected a null Room to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemoryLessonRepository().save(null);
            fail("Expected a null Lesson to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemoryAbsenceRepository().save(null);
            fail("Expected a null Absence to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemoryProposalRepository().save(null);
            fail("Expected a null Proposal to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemoryStudentRepository().save(null);
            fail("Expected a null Student to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new InMemoryNotificationRepository().save(null);
            fail("Expected a null Notification to be rejected");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
    }
}
