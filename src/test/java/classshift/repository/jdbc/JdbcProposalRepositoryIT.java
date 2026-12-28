package classshift.repository.jdbc;

import classshift.database.DatabaseException;
import classshift.model.*;
import classshift.service.TimetableService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JdbcProposalRepositoryIT {
    private final IsolatedPostgresSchema database = new IsolatedPostgresSchema();
    private final JdbcProposalRepository proposals = new JdbcProposalRepository(database);
    private final JdbcLessonRepository lessons = new JdbcLessonRepository(database);
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate created = monday.minusDays(2);
    private Lesson math;
    private AffectedLesson affected;

    @BeforeEach
    void setUp() throws SQLException, IOException {
        database.initialize();
        database.loadDemo();
        math = lessons.findById("DEMO_11A_1_MATH");
        affected = new AffectedLesson(math, monday, LessonPriority.PREFERRED);
    }

    @AfterEach
    void tearDown() throws SQLException {
        database.close();
    }

    private Proposal cancellation(String id) {
        return new Proposal(id, created, List.of(ChangeItem.cancel(affected)));
    }

    private Proposal swap(String id, Lesson partner, LocalDate date) {
        AffectedLesson other = new AffectedLesson(partner, date, LessonPriority.REQUIRED);
        return new Proposal(id, created, List.of(
                ChangeItem.move(affected, date, math.getRoom(), partner.getPeriods().getFirst()),
                ChangeItem.move(other, monday, partner.getRoom(), math.getPeriods().getFirst())));
    }

    @Test
    void pendingAlternativesAndCreationDateRemainDistinct() {
        assertNull(proposals.findById("missing"));
        assertTrue(proposals.findAll().isEmpty());
        proposals.save(cancellation("P1"));
        Teacher teacher = new JdbcTeacherRepository(database).findById("DEMO_T_BG");
        ChangeItem substitute = ChangeItem.substitute(affected, teacher, monday, math.getRoom(), new Period(3));
        proposals.save(new Proposal("P2", monday, List.of(substitute)));
        assertEquals(2, proposals.findByStatus(ProposalStatus.PENDING).size());
        assertEquals("P1", proposals.findByCreationDate(created).getFirst().getId());
        assertEquals(1, proposals.findByCreationDate(monday).size());
        ChangeItem restored = new JdbcProposalRepository(database).findById("P2").getChanges().getFirst();
        assertEquals(substitute, restored);
        assertEquals(teacher.getName(), restored.getProposedTeacher().getName());
        assertEquals(math.getPeriods(), restored.getProposedPeriods());
        assertEquals(math.getSubject().getName(), restored.getLesson().getSubject().getName());
        assertEquals(math.getSchoolClass().getName(), restored.getLesson().getSchoolClass().getName());
    }

    @Test
    void restoresTerminalStatusesAndNullCancellationDestination() {
        Proposal approved = cancellation("P1");
        approved.approve();
        proposals.save(approved);
        Proposal rejected = cancellation("P2");
        proposals.save(rejected);
        rejected.reject();
        proposals.save(rejected);
        assertEquals(ProposalStatus.REJECTED, proposals.findById("P2").getStatus());
        assertTrue(proposals.findByStatus(ProposalStatus.PENDING).isEmpty());
        Proposal result = proposals.findByStatus(ProposalStatus.APPROVED).getFirst();
        assertEquals(ProposalStatus.APPROVED, result.getStatus());
        ChangeItem cancel = result.getChanges().getFirst();
        assertEquals(LessonPriority.PREFERRED, cancel.getPriority());
        assertNull(cancel.getProposedTeacher());
        assertNull(cancel.getProposedRoom());
        assertNull(cancel.getProposedDate());
        assertNull(cancel.getProposedStartingPeriod());
        assertTrue(cancel.getProposedPeriods().isEmpty());
    }

    @Test
    void preservesOrderAndOriginalTeachersForSameAndCrossDateSwaps() {
        Proposal same = swap("P1", lessons.findById("DEMO_11A_1_EN"), monday);
        Proposal cross = swap("P2", lessons.findById("DEMO_11A_2_BG"), monday.plusDays(1));
        proposals.save(same);
        proposals.save(cross);
        List<Proposal> loaded = proposals.findAll();
        assertEquals(same.getChanges(), loaded.getFirst().getChanges());
        assertEquals(cross.getChanges(), loaded.getLast().getChanges());
        assertEquals(math.getTeacher(), loaded.getLast().getChanges().getFirst().getProposedTeacher());
        assertEquals(List.of(new Period(1), new Period(2)), loaded.getLast().getChanges().getFirst().getProposedPeriods());
    }

    @Test
    void approvedCompactionChangesOnlyTheEffectiveTimetable() {
        Lesson cs = lessons.findById("DEMO_11A_1_CS");
        ChangeItem move = ChangeItem.move(new AffectedLesson(cs, monday, LessonPriority.REQUIRED),
                monday, cs.getRoom(), new Period(3));
        Proposal compact = new Proposal("P1", created, List.of(ChangeItem.cancel(affected), move));
        proposals.save(compact);
        compact.approve();
        proposals.save(compact);
        assertEquals(compact.getChanges(), proposals.findById("P1").getChanges());
        TimetableService service = new TimetableService(lessons, new JdbcProposalRepository(database));
        List<ScheduledLesson> day = service.getTimetable(monday);
        assertEquals(7, day.size());
        int changed = 0;
        for (ScheduledLesson item : day) {
            assertNotEquals(math, item.getLesson());
            if (item.isChanged()) {
                changed++;
                assertEquals(cs, item.getLesson());
                assertEquals(math.getPeriods(), item.getPeriods());
            }
        }
        assertEquals(1, changed);
        assertEquals(8, service.getTimetable(monday.plusWeeks(1)).size());
        assertEquals(cs.getPeriods(), lessons.findById(cs.getId()).getPeriods());
    }

    @Test
    void approvedProposalCannotBeReplacedOrReopened() {
        Proposal original = cancellation("P1");
        original.approve();
        proposals.save(original);
        proposals.save(original);
        Proposal replacement = swap("P1", lessons.findById("DEMO_11A_1_EN"), monday);
        replacement.approve();
        for (Proposal invalid : List.of(replacement, cancellation("P1"))) {
            try {
                proposals.save(invalid);
                fail("Expected an immutable decision");
            } catch (IllegalStateException expected) {
                assertEquals(original.getChanges(), proposals.findById("P1").getChanges());
                assertEquals(ProposalStatus.APPROVED, proposals.findById("P1").getStatus());
            }
        }
    }

    @Test
    void duplicateSecondChangeRollsBackNewAndReplacedProposals() {
        Proposal invalid = new Proposal("P1", monday, List.of(ChangeItem.cancel(affected), ChangeItem.cancel(affected)));
        assertDuplicateFailure(invalid);
        assertNull(proposals.findById("P1"));
        Proposal original = swap("P1", lessons.findById("DEMO_11A_1_EN"), monday);
        proposals.save(original);
        assertDuplicateFailure(invalid);
        assertEquals(original.getChanges(), proposals.findById("P1").getChanges());
        assertEquals(created, proposals.findById("P1").getDate());
        proposals.save(cancellation("P1"));
        assertEquals(1, proposals.findById("P1").getChanges().size());
    }

    @Test
    void staleLessonWithSameIdCannotBeSavedOrApproved() {
        Lesson stale = new Lesson(math.getId(), math.getDayOfWeek(), math.getTeacher(), math.getSubject(),
                math.getSchoolClass(), math.getRoom(), List.of(new Period(3)));
        AffectedLesson occurrence = new AffectedLesson(stale, monday, LessonPriority.PREFERRED);
        Proposal invalid = new Proposal("P1", created, List.of(ChangeItem.cancel(occurrence)));
        try {
            proposals.save(invalid);
            fail("Expected stale duration to be rejected");
        } catch (IllegalStateException expected) {
            assertNull(proposals.findById("P1"));
        }
        proposals.save(cancellation("P1"));
        invalid.approve();
        try {
            proposals.save(invalid);
            fail("Expected the decision to preserve the original duration");
        } catch (IllegalStateException expected) {
            assertEquals(ProposalStatus.PENDING, proposals.findById("P1").getStatus());
        }
    }

    private void assertDuplicateFailure(Proposal proposal) {
        try {
            proposals.save(proposal);
            fail("Expected duplicate occurrence");
        } catch (DatabaseException failure) {
            assertEquals("23505", assertInstanceOf(SQLException.class, failure.getCause()).getSQLState());
        }
    }
}
