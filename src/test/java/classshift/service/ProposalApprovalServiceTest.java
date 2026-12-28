package classshift.service;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.InMemoryAbsenceRepository;
import classshift.repository.memory.InMemoryLessonRepository;
import classshift.repository.memory.InMemoryProposalRepository;
import classshift.repository.memory.InMemoryTeacherAvailabilityRepository;
import classshift.repository.memory.InMemoryStudentRepository;
import classshift.repository.memory.InMemoryNotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProposalApprovalServiceTest {
    private static class TrackingRepository extends InMemoryProposalRepository {
        private int saves;
        private boolean failSave;

        @Override
        public void save(Proposal proposal) {
            if (failSave) {
                throw new IllegalStateException("Save failed");
            }
            super.save(proposal);
            saves++;
        }
    }

    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate tuesday = monday.plusDays(1);
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final Teacher substitute = new Teacher("T1", "Elena");
    private final Room room = new Room("R1", "201");
    private final List<Period> early = List.of(new Period(1), new Period(2));
    private final List<Period> middle = List.of(new Period(3), new Period(4));
    private final List<Period> late = List.of(new Period(5), new Period(6));
    private final Lesson english = lesson("English", monday, early);
    private final Lesson math = lesson("Math", monday, middle);
    private final Lesson history = lesson("History", monday, late);
    private final Lesson biology = lesson("Biology", tuesday, early);
    private final AffectedLesson affected = new AffectedLesson(math, monday, LessonPriority.PREFERRED);
    private final ChangeItem cancel = ChangeItem.cancel(affected);
    private final ChangeItem cover = ChangeItem.substitute(affected, substitute, monday, room, middle.getFirst());
    private final TrackingRepository proposals = new TrackingRepository();
    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalApprovalService service = serviceOn(monday);

    private ProposalApprovalService serviceOn(LocalDate today) {
        ZoneId zone = ZoneId.of("Europe/Sofia");
        Clock clock = Clock.fixed(today.atStartOfDay(zone).toInstant(), zone);
        NotificationService notifications = new NotificationService(proposals,
                new InMemoryStudentRepository(), new InMemoryNotificationRepository());
        return new ProposalApprovalService(proposals, new ProposalValidator(timetable, availability, clock), notifications);
    }

    private Lesson lesson(String id, LocalDate date, List<Period> periods) {
        return new Lesson(id, date.getDayOfWeek(), new Teacher("T" + id, id),
                new Subject("S" + id, id), group, room, periods);
    }

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, substitute, english.getTeacher(), math.getTeacher(), history.getTeacher(),
                biology.getTeacher());
        for (Lesson lesson : List.of(english, math, history, biology)) {
            lessons.save(lesson);
        }
    }

    private Proposal submit(String id, ChangeItem... changes) {
        Proposal proposal = new Proposal(id, monday.minusDays(1), List.of(changes));
        service.savePending(proposal);
        return proposal;
    }

    private ChangeItem partnerMove(Lesson partner, LocalDate from) {
        AffectedLesson source = new AffectedLesson(partner, from, LessonPriority.REQUIRED);
        return ChangeItem.move(source, monday, room, middle.getFirst());
    }

    private void assertSlot(ScheduledLesson actual, Lesson lesson, LocalDate original, List<Period> periods) {
        assertSame(lesson, actual.getLesson());
        assertEquals(original, actual.getOriginalDate());
        assertEquals(periods, actual.getPeriods());
    }

    @Test
    void pendingReviewDoesNotExposeMutableStoredDecisions() {
        Proposal candidate = submit("P1", cover);
        assertEquals(1, proposals.saves);
        assertEquals(List.of(candidate), service.getPendingProposals());
        candidate.approve();
        service.getPendingProposals().getFirst().reject();
        assertEquals(ProposalStatus.PENDING, proposals.findById("P1").getStatus());
        assertTrue(timetable.isUnchanged(affected));
    }

    @Test
    void invalidAndDecidedProposalsCannotBeSubmitted() {
        Proposal decided = new Proposal("P1", monday, List.of(cover));
        decided.approve();
        Proposal conflict = new Proposal("P2", monday, List.of(partnerMove(history, monday)));
        for (Proposal proposal : List.of(decided, conflict)) {
            try {
                service.savePending(proposal);
                fail("Expected invalid submission to fail");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains(proposal.getId()));
            }
        }
        assertEquals(0, proposals.saves);
        assertTrue(proposals.findAll().isEmpty());
    }

    @Test
    void substitutionIsExplicitlySavedAndLeavesWeeklyTeacherUnchanged() {
        Proposal original = submit("P1", cover);
        Proposal approved = service.approve("P1");
        assertEquals(2, proposals.saves);
        assertEquals(ProposalStatus.APPROVED, proposals.findById("P1").getStatus());
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());
        assertEquals(original.getDate(), approved.getDate());
        assertEquals(original.getChanges(), approved.getChanges());
        assertTrue(service.getPendingProposals().isEmpty());
        assertEquals(substitute, timetable.getTimetable(monday).get(1).getTeacher());
        assertEquals(math.getTeacher(), timetable.getTimetable(monday.plusWeeks(1)).get(1).getTeacher());
        assertSame(math, lessons.findById("Math"));
    }

    @Test
    void sameDaySwapExchangesBothDoubleLessons() {
        submit("P1", ChangeItem.move(affected, monday, room, late.getFirst()), partnerMove(history, monday));
        service.approve("P1");
        List<ScheduledLesson> day = timetable.getTimetable(monday);
        assertEquals(3, day.size());
        assertSlot(day.getFirst(), english, monday, early);
        assertSlot(day.get(1), history, monday, middle);
        assertSlot(day.getLast(), math, monday, late);
        assertEquals(middle, lessons.findById("Math").getPeriods());
        assertEquals(late, lessons.findById("History").getPeriods());
    }

    @Test
    void crossDateSwapUpdatesBothDaysOnlyForThatWeek() {
        submit("P1", partnerMove(biology, tuesday), ChangeItem.move(affected, tuesday, room, early.getFirst()));
        service.approve("P1");
        assertSlot(timetable.getTimetable(monday).get(1), biology, tuesday, middle);
        assertSlot(timetable.getTimetable(tuesday).getFirst(), math, monday, early);
        assertEquals(1, timetable.getTimetable(tuesday).size());
        assertSlot(timetable.getTimetable(monday.plusWeeks(1)).get(1), math, monday.plusWeeks(1), middle);
        assertSlot(timetable.getTimetable(tuesday.plusWeeks(1)).getFirst(), biology, tuesday.plusWeeks(1), early);
    }

    @Test
    void cancellationRemovesOnlyTheTargetOccurrence() {
        submit("P1", cancel);
        service.approve("P1");
        List<ScheduledLesson> day = timetable.getTimetable(monday);
        assertEquals(2, day.size());
        assertSlot(day.getFirst(), english, monday, early);
        assertSlot(day.getLast(), history, monday, late);
        assertEquals(3, timetable.getTimetable(monday.plusWeeks(1)).size());
    }

    @Test
    void compactionAppliesCancellationAndMovementTogether() {
        submit("P1", partnerMove(history, monday), cancel);
        service.approve("P1");
        List<ScheduledLesson> day = timetable.getTimetable(monday);
        assertEquals(2, day.size());
        assertSlot(day.getFirst(), english, monday, early);
        assertSlot(day.getLast(), history, monday, middle);
        assertEquals(late, lessons.findById("History").getPeriods());
    }

    @Test
    void rejectionIsSavedEvenWhenCandidateHasBecomeInvalid() {
        submit("P1", cover);
        absences.save(new Absence("A1", substitute, monday, middle));
        Proposal rejected = service.reject("P1");
        assertEquals(ProposalStatus.REJECTED, rejected.getStatus());
        assertEquals(ProposalStatus.REJECTED, proposals.findById("P1").getStatus());
        assertEquals(2, proposals.saves);
        assertTrue(service.getPendingProposals().isEmpty());
        assertTrue(timetable.isUnchanged(affected));
    }

    @Test
    void unknownIdentifiersFailForBothDecisions() {
        try {
            service.approve("Missing");
            fail("Unknown proposal was approved");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Missing"));
        }
        try {
            service.reject("Missing");
            fail("Unknown proposal was rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Missing"));
        }
        assertEquals(0, proposals.saves);
    }

    @Test
    void neitherDecisionCanBeRepeatedReversedOrOverwritten() {
        submit("P1", cover);
        submit("P2", cancel);
        service.approve("P1");
        service.reject("P2");
        for (String id : List.of("P1", "P2")) {
            Proposal stored = proposals.findById(id);
            ProposalStatus status = stored.getStatus();
            try {
                service.approve(id);
                fail("Cannot approve a decided proposal");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains(status.name()));
            }
            try {
                service.reject(id);
                fail("Cannot reject a decided proposal");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains(status.name()));
            }
            try {
                submit(id, ChangeItem.move(new AffectedLesson(biology, tuesday, LessonPriority.REQUIRED),
                        tuesday, room, late.getFirst()));
                fail("Cannot replace a previous decision");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains("already exists"));
            }
            assertEquals(status, proposals.findById(id).getStatus());
        }
        assertEquals(4, proposals.saves);
    }

    private void assertBlocked(ProposalApprovalService reviewer, String id, String reason) {
        Proposal stored = proposals.findById(id);
        int saves = proposals.saves;
        try {
            reviewer.approve(id);
            fail("Expected fresh validation to block approval");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains(reason), expected.getMessage());
        }
        assertEquals(saves, proposals.saves);
        assertSame(stored, proposals.findById(id));
        assertEquals(ProposalStatus.PENDING, stored.getStatus());
    }

    @Test
    void approvalBlocksConflictingAlternativeAndLeavesOtherPendingProposalsAlone() {
        submit("P1", cover);
        Proposal alternative = submit("P2", cancel);
        Proposal unrelated = submit("P3", ChangeItem.cancel(new AffectedLesson(biology, tuesday, LessonPriority.OPTIONAL)));
        service.approve("P1");
        assertBlocked(service, "P2", "changed lesson");
        assertEquals(List.of(alternative, unrelated), service.getPendingProposals());
        assertEquals(ProposalStatus.APPROVED, service.approve("P3").getStatus());
    }

    @Test
    void newAbsenceBlocksApprovalWithoutChangingStoredProposal() {
        submit("P1", cover);
        absences.save(new Absence("A1", substitute, monday, List.of(new Period(4))));
        assertBlocked(service, "P1", "absent");
        assertTrue(timetable.isUnchanged(affected));
    }

    @Test
    void approvalRechecksDateOnTheDayOfDecision() {
        submit("P1", cancel);
        assertBlocked(serviceOn(tuesday), "P1", "past");
    }

    @Test
    void failedDecisionSavesLeavePendingStateAndAllowRetry() {
        submit("P1", cover);
        submit("P2", cancel);
        proposals.failSave = true;
        try {
            service.approve("P1");
            fail("Save failure must propagate");
        } catch (IllegalStateException expected) {
            assertEquals("Save failed", expected.getMessage());
        }
        try {
            service.reject("P2");
            fail("Save failure must propagate");
        } catch (IllegalStateException expected) {
            assertEquals("Save failed", expected.getMessage());
        }
        assertEquals(2, service.getPendingProposals().size());
        assertTrue(timetable.isUnchanged(affected));
        proposals.failSave = false;
        assertEquals(ProposalStatus.APPROVED, service.approve("P1").getStatus());
        assertEquals(ProposalStatus.REJECTED, service.reject("P2").getStatus());
    }
}
