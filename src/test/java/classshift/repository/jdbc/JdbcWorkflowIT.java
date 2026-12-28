package classshift.repository.jdbc;

import classshift.JdbcApplication;
import classshift.model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JdbcWorkflowIT {
    private final IsolatedPostgresSchema database = new IsolatedPostgresSchema();
    private final Clock clock = Clock.systemDefaultZone();
    private final LocalDate monday = LocalDate.now(clock).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
    private final LocalDate tuesday = monday.plusDays(1);
    private JdbcApplication app;
    private Lesson math;
    private Absence absence;
    private List<Proposal> options;

    @BeforeEach
    void registerAbsence() throws IOException, SQLException {
        database.initialize();
        database.loadDemo();
        JdbcApplication writer = new JdbcApplication(database, clock);
        math = writer.getLessons().findById("DEMO_11A_1_MATH");
        writer.getAbsences().save(new Absence("A1", math.getTeacher(), monday, math.getPeriods()));

        app = new JdbcApplication(database, clock);
        absence = app.getAbsences().findById("A1");
        List<ScheduledLesson> affected = app.getAffectedLessons().findAffectedLessons(absence);
        assertEquals(1, affected.size());
        assertEquals(math, affected.getFirst().getLesson());
        assertEquals(monday, affected.getFirst().getDate());
        AffectedLesson source = app.getAffectedLessons().assignPriority(affected.getFirst(), LessonPriority.REQUIRED);
        options = app.getGenerator().generateProposals(source);
    }

    @AfterEach
    void tearDown() throws SQLException {
        database.close();
    }

    private Proposal substitution() {
        return options.stream().filter(p -> {
            ChangeItem change = p.getChanges().getFirst();
            return change.getType() == ChangeType.SUBSTITUTE
                    && change.getProposedTeacher().getId().equals("DEMO_T_BG");
        }).findFirst().orElseThrow();
    }

    private Proposal swapWith(String partnerId) {
        return options.stream().filter(p -> p.getChanges().size() == 2
                && p.getChanges().getLast().getLesson().getId().equals(partnerId)).findFirst().orElseThrow();
    }

    private void approve(Proposal proposal) {
        app.getApproval().savePending(proposal);
        new JdbcApplication(database, clock).getApproval().approve(proposal.getId());
        app = new JdbcApplication(database, clock);
        assertEquals(ProposalStatus.APPROVED, app.getProposals().findById(proposal.getId()).getStatus());
        assertTrue(app.getAffectedLessons().findAffectedLessons(absence).isEmpty());
        List<Notification> notices = app.getNotifications().findByProposal(proposal);
        assertEquals(5, notices.size());
        assertEquals(5, notices.stream().map(Notification::getStudent).distinct().count());
        assertTrue(app.getNotificationService().generatePending(proposal.getId()).isEmpty());
        assertEquals(5, app.getNotifications().findAll().size());
    }

    private void assertSlot(LocalDate date, String lessonId, LocalDate originalDate, int start, String teacherId) {
        List<ScheduledLesson> matches = app.getTimetable().getTimetable(date).stream()
                .filter(item -> item.getLesson().getId().equals(lessonId)).toList();
        assertEquals(1, matches.size());
        ScheduledLesson slot = matches.getFirst();
        assertEquals(originalDate, slot.getOriginalDate());
        assertEquals(List.of(new Period(start), new Period(start + 1)), slot.getPeriods());
        assertEquals(teacherId, slot.getTeacher().getId());
        assertEquals(slot.getLesson().getRoom(), slot.getRoom());
    }

    @Test
    void substitutionBlocksACompetingPendingSwap() {
        Proposal stale = swapWith("DEMO_11A_1_EN");
        app.getApproval().savePending(stale);
        approve(substitution());
        assertThrows(IllegalArgumentException.class, () -> app.getApproval().approve(stale.getId()));
        assertEquals(ProposalStatus.PENDING, app.getProposals().findById(stale.getId()).getStatus());
        assertTrue(app.getNotifications().findByProposal(stale).isEmpty());
        assertSlot(monday, math.getId(), monday, 3, "DEMO_T_BG");
        assertSlot(monday, "DEMO_11A_1_EN", monday, 1, "DEMO_T_EN");
        assertSlot(monday.plusWeeks(1), math.getId(), monday.plusWeeks(1), 3, "DEMO_T_MATH");
    }

    @Test
    void sameDaySwapExchangesBothBlocks() {
        approve(swapWith("DEMO_11A_1_EN"));
        assertSlot(monday, math.getId(), monday, 1, "DEMO_T_MATH");
        assertSlot(monday, "DEMO_11A_1_EN", monday, 3, "DEMO_T_EN");
    }

    @Test
    void crossDateSwapRemovesBothSourcesAndPreservesOriginalDates() {
        approve(swapWith("DEMO_11A_2_BG"));
        assertSlot(monday, "DEMO_11A_2_BG", tuesday, 3, "DEMO_T_BG");
        assertSlot(tuesday, math.getId(), monday, 1, "DEMO_T_MATH");
        assertTrue(app.getTimetable().getTimetable(monday).stream().noneMatch(s -> s.getLesson().equals(math)));
        assertTrue(app.getTimetable().getTimetable(tuesday).stream()
                .noneMatch(s -> s.getLesson().getId().equals("DEMO_11A_2_BG")));
    }

    @Test
    void unavailableSecondPeriodBlocksApprovalAndRejectionLeavesTimetableIntact() {
        List<Lesson> before = app.getTimetable().getTimetable(monday).stream().map(ScheduledLesson::getLesson).toList();
        Proposal pending = substitution();
        app.getApproval().savePending(pending);
        Teacher substitute = pending.getChanges().getFirst().getProposedTeacher();
        app.getWorkingHours().save(new TeacherAvailability(substitute, DayOfWeek.MONDAY,
                List.of(new Period(1), new Period(2), new Period(3), new Period(5), new Period(6))));

        JdbcApplication reviewer = new JdbcApplication(database, clock);
        assertTrue(reviewer.getRanking().rank(reviewer.getApproval().getPendingProposals()).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> reviewer.getApproval().approve(pending.getId()));
        assertEquals(ProposalStatus.PENDING, reviewer.getProposals().findById(pending.getId()).getStatus());
        reviewer.getApproval().reject(pending.getId());

        app = new JdbcApplication(database, clock);
        assertEquals(ProposalStatus.REJECTED, app.getProposals().findById(pending.getId()).getStatus());
        assertTrue(app.getApproval().getPendingProposals().isEmpty());
        assertTrue(app.getNotifications().findAll().isEmpty());
        assertSlot(monday, math.getId(), monday, 3, "DEMO_T_MATH");
        List<ScheduledLesson> after = app.getTimetable().getTimetable(monday);
        assertEquals(before, after.stream().map(ScheduledLesson::getLesson).toList());
        assertTrue(after.stream().noneMatch(ScheduledLesson::isChanged));
    }
}
