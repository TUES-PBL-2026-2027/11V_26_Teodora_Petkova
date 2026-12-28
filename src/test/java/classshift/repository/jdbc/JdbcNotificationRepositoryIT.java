package classshift.repository.jdbc;

import classshift.JdbcApplication;
import classshift.database.DatabaseException;
import classshift.model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.DayOfWeek;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JdbcNotificationRepositoryIT {
    private final IsolatedPostgresSchema database = new IsolatedPostgresSchema();
    private final Clock clock = Clock.systemDefaultZone();
    private final LocalDate monday = LocalDate.now(clock).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
    private final JdbcApplication app = new JdbcApplication(database, clock);
    private Lesson math;
    private List<Student> students;

    @BeforeEach
    void setUp() throws IOException, SQLException {
        database.initialize();
        database.loadDemo();
        math = app.getLessons().findById("DEMO_11A_1_MATH");
        students = app.getStudents().findBySchoolClass(math.getSchoolClass());
    }

    @AfterEach
    void tearDown() throws SQLException {
        database.close();
    }

    private Proposal approvedCancellation() {
        AffectedLesson source = new AffectedLesson(math, monday, LessonPriority.OPTIONAL);
        Proposal proposal = new Proposal("P1", monday, List.of(ChangeItem.cancel(source)));
        proposal.approve();
        app.getProposals().save(proposal);
        return proposal;
    }

    @Test
    void loadingApprovedProposalDoesNotGenerateNotifications() {
        approvedCancellation();
        JdbcApplication reader = new JdbcApplication(database, clock);
        assertEquals(ProposalStatus.APPROVED, reader.getProposals().findById("P1").getStatus());
        assertTrue(reader.getNotifications().findAll().isEmpty());
        assertNull(reader.getNotifications().findById("missing"));
    }

    @Test
    void restoresAllStatusesRecipientsAndAssociatedChanges() {
        Proposal proposal = approvedCancellation();
        Notification first = new Notification("N1", proposal, students.getFirst());
        app.getNotifications().save(first);
        first.markAsSent();
        app.getNotifications().save(first);
        Notification second = new Notification("N2", proposal, students.get(1));
        second.markAsFailed();
        app.getNotifications().save(second);
        app.getNotifications().save(new Notification("N3", proposal, students.get(2)));
        JdbcNotificationRepository reader = new JdbcNotificationRepository(database);
        assertEquals(3, reader.findAll().size());
        assertEquals(3, reader.findByProposal(proposal).size());
        assertEquals(List.of(first), reader.findByStudent(students.getFirst()));
        assertTrue(reader.findByStudent(students.getLast()).isEmpty());
        assertEquals(List.of(second), reader.findByStatus(NotificationStatus.FAILED));
        assertEquals("N3", reader.findByStatus(NotificationStatus.PENDING).getFirst().getId());
        Notification sent = reader.findById("N1");
        assertEquals(NotificationStatus.SENT, sent.getStatus());
        assertEquals(NotificationStatus.FAILED, reader.findById("N2").getStatus());
        assertEquals(students.getFirst(), sent.getStudent());
        assertEquals(math.getSchoolClass().getName(), sent.getStudent().getSchoolClass().getName());
        assertEquals(ProposalStatus.APPROVED, sent.getProposal().getStatus());
        assertEquals(proposal.getChanges(), sent.getProposal().getChanges());
        assertEquals(2, app.getNotificationService().generatePending("P1").size());
        assertEquals(5, reader.findAll().size());
    }

    @Test
    void duplicateRecipientIsRejectedWithoutReplacingTheOriginal() {
        Proposal proposal = approvedCancellation();
        Student recipient = students.getFirst();
        app.getNotifications().save(new Notification("N1", proposal, recipient));
        try {
            app.getNotifications().save(new Notification("N2", proposal, recipient));
            fail("Expected unique proposal and student constraint");
        } catch (DatabaseException failure) {
            assertEquals("23505", assertInstanceOf(SQLException.class, failure.getCause()).getSQLState());
        }
        assertNull(app.getNotifications().findById("N2"));
        assertEquals("N1", app.getNotifications().findByStudent(recipient).getFirst().getId());
    }

    @Test
    void finalNotificationCannotBeResetOrReassigned() {
        Proposal proposal = approvedCancellation();
        Notification sent = new Notification("N1", proposal, students.getFirst());
        sent.markAsSent();
        app.getNotifications().save(sent);
        for (Student student : List.of(students.getFirst(), students.getLast())) {
            try {
                app.getNotifications().save(new Notification("N1", proposal, student));
                fail("Expected immutable final notification");
            } catch (IllegalStateException expected) {
                Notification stored = app.getNotifications().findById("N1");
                assertEquals(NotificationStatus.SENT, stored.getStatus());
                assertEquals(students.getFirst(), stored.getStudent());
            }
        }
    }

    @Test
    void generatedCompactionSurvivesApprovalAndRestartWithFivePendingRecipients() {
        assertEquals(8, app.getTeachers().findAll().size());
        assertEquals(8, app.getSubjects().findAll().size());
        assertEquals(8, app.getRooms().findAll().size());
        assertEquals(2, app.getSchoolClasses().findAll().size());
        assertEquals(40, app.getWorkingHours().findAll().size());
        app.getAbsences().save(new Absence("A1", math.getTeacher(), monday, math.getPeriods()));
        Absence absence = app.getAbsences().findById("A1");
        ScheduledLesson source = app.getAffectedLessons().findAffectedLessons(absence).getFirst();
        AffectedLesson affected = app.getAffectedLessons().assignPriority(source, LessonPriority.OPTIONAL);
        List<Proposal> options = app.getGenerator().generateProposals(affected);
        List<ScoredProposal> ranked = app.getRanking().rank(options);
        assertEquals(options.size(), ranked.size());
        assertEquals(List.of(4, 4, 10, 10, 10, 10, 10, 10, 30, 30, 65),
                ranked.stream().map(option -> option.getScore().getTotalPenalty()).toList());
        Proposal compact = ranked.getFirst().getProposal();
        assertTrue(compact.getChanges().contains(ChangeItem.cancel(affected)));
        assertEquals("DEMO_11A_1_CS", compact.getChanges().getLast().getLesson().getId());
        app.getApproval().savePending(compact);
        assertTrue(app.getNotifications().findAll().isEmpty());
        JdbcApplication reviewer = new JdbcApplication(database, clock);
        Proposal approved = reviewer.getApproval().approve(compact.getId());
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());

        JdbcApplication reader = new JdbcApplication(database, clock);
        assertTrue(reader.getApproval().getPendingProposals().isEmpty());
        List<Notification> generated = reader.getNotifications().findByProposal(approved);
        assertEquals(5, generated.size());
        for (Notification notification : generated) {
            assertEquals(NotificationStatus.PENDING, notification.getStatus());
            assertTrue(students.contains(notification.getStudent()));
            assertEquals(compact.getChanges(), notification.getProposal().getChanges());
            assertEquals(2, reader.getNotificationService().buildMessage(notification).split("\n").length);
        }
        assertTrue(reader.getNotificationService().generatePending(approved.getId()).isEmpty());
        assertEquals(5, reader.getNotifications().findAll().size());
        List<ScheduledLesson> effective = reader.getTimetable().getTimetable(monday);
        assertEquals(7, effective.size());
        for (ScheduledLesson item : effective) {
            assertNotEquals(math, item.getLesson());
        }
        List<ScheduledLesson> classDay = effective.stream()
                .filter(item -> item.getLesson().getSchoolClass().equals(math.getSchoolClass())).toList();
        assertEquals(2, classDay.size());
        assertEquals("DEMO_11A_1_CS", classDay.getLast().getLesson().getId());
        assertEquals(math.getPeriods(), classDay.getLast().getPeriods());
        assertEquals(8, reader.getTimetable().getTimetable(monday.plusWeeks(1)).size());
    }
}
