package classshift.service;

import classshift.model.*;
import classshift.repository.memory.*;
import classshift.strategy.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TeacherAvailabilityIntegrationTest {
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate tuesday = monday.plusDays(1);
    private final ZoneId zone = ZoneId.of("Europe/Sofia");
    private final Clock clock = Clock.fixed(monday.atStartOfDay(zone).toInstant(), zone);
    private final Teacher maria = new Teacher("T1", "Maria");
    private final Teacher ivan = new Teacher("T2", "Ivan");
    private final Teacher elena = new Teacher("T3", "Elena");
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final Room room = new Room("R1", "201");
    private final List<Period> early = List.of(new Period(1), new Period(2));
    private final List<Period> middle = List.of(new Period(3), new Period(4));
    private final List<Period> late = List.of(new Period(5), new Period(6));
    private final Lesson math = new Lesson("L1", monday.getDayOfWeek(), maria, new Subject("S1", "Math"),
            group, room, middle);
    private final AffectedLesson affected = new AffectedLesson(math, monday, LessonPriority.PREFERRED);
    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryTeacherRepository teachers = new InMemoryTeacherRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final InMemoryTeacherAvailabilityRepository hours = new InMemoryTeacherAvailabilityRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, hours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability, clock);
    private final SubstitutionStrategy substitution = new SubstitutionStrategy(teachers, timetable, availability, clock);
    private final SwapStrategy swap = new SwapStrategy(timetable, validator, clock);
    private final CancellationStrategy cancellation = new CancellationStrategy(timetable, validator, clock);
    private final ProposalGenerator generator = new ProposalGenerator(List.of(substitution, swap, cancellation),
            validator, clock);

    @BeforeEach
    void setUp() {
        lessons.save(math);
        teachers.save(maria);
        teachers.save(ivan);
    }

    private void configure(Teacher teacher, LocalDate date, List<Period> periods) {
        hours.save(new TeacherAvailability(teacher, date.getDayOfWeek(), periods));
    }

    private void addPartner(LocalDate date) {
        lessons.save(new Lesson("L2", date.getDayOfWeek(), ivan, new Subject("S2", "History"), group, room, late));
    }

    @Test
    void missingAndEmptyEntriesNeverPermitNewLessons() {
        assertFalse(availability.isTeacherAvailable(ivan, monday, middle));
        configure(ivan, tuesday, middle);
        assertFalse(availability.isTeacherAvailable(ivan, monday, middle));
        configure(ivan, monday, List.of());
        assertFalse(availability.isTeacherAvailable(ivan, monday, middle));
        assertTrue(substitution.generateProposals(affected).isEmpty());
    }

    @Test
    void explicitlyConfiguredNonConsecutiveHoursRepeatWeekly() {
        configure(ivan, monday, List.of(new Period(1), new Period(5)));
        assertTrue(availability.isTeacherAvailable(ivan, monday, List.of(new Period(1))));
        assertTrue(availability.isTeacherAvailable(ivan, monday.plusWeeks(1), List.of(new Period(5))));
        assertFalse(availability.isTeacherAvailable(ivan, monday, middle));
    }

    @Test
    void excludingOccurrenceDoesNotExcludeWorkingHoursOrAbsences() {
        assertFalse(availability.isTeacherAvailable(maria, monday, middle, affected));
        configure(maria, monday, middle);
        assertTrue(availability.isTeacherAvailable(maria, monday, middle, affected));
        absences.save(new Absence("A1", maria, monday, List.of(new Period(4))));
        assertFalse(availability.isTeacherAvailable(maria, monday, middle, affected));
    }

    @Test
    void teachingAnotherClassStillBlocksConfiguredTeacher() {
        configure(ivan, monday, middle);
        lessons.save(new Lesson("Other", monday.getDayOfWeek(), ivan, math.getSubject(),
                new SchoolClass("C2", "11A"), new Room("R2", "202"), List.of(new Period(4))));
        assertFalse(availability.isTeacherAvailable(ivan, monday, middle));
        assertTrue(substitution.generateProposals(affected).isEmpty());
    }

    @Test
    void doubleSubstitutionRequiresBothPeriodsAtGenerationAndValidation() {
        configure(ivan, monday, List.of(new Period(3)));
        Proposal cover = new Proposal("P1", monday, List.of(ChangeItem.substitute(affected, ivan, monday,
                room, middle.getFirst())));
        assertTrue(substitution.generateProposals(affected).isEmpty());
        assertFalse(validator.validate(cover).isValid());
        configure(ivan, monday, middle);
        assertEquals(1, substitution.generateProposals(affected).size());
        assertTrue(validator.validate(cover).isValid());
        absences.save(new Absence("A1", ivan, monday, List.of(new Period(3))));
        assertTrue(substitution.generateProposals(affected).isEmpty());
        assertFalse(validator.validate(cover).isValid());
    }

    @Test
    void sameDaySwapChecksBothDestinationsAfterReleasingOriginalSlots() {
        addPartner(monday);
        configure(maria, monday, late);
        configure(ivan, monday, late);
        assertTrue(swap.generateProposals(affected).isEmpty());
        configure(ivan, monday, middle);
        assertEquals(1, swap.generateProposals(affected).size());
        configure(maria, monday, middle);
        assertTrue(swap.generateProposals(affected).isEmpty());
    }

    @Test
    void crossDateSwapUsesEachDestinationWeekday() {
        addPartner(tuesday);
        configure(maria, monday, late);
        configure(ivan, tuesday, middle);
        assertTrue(swap.generateProposals(affected).isEmpty());
        configure(maria, tuesday, late);
        assertTrue(swap.generateProposals(affected).isEmpty());
        configure(ivan, monday, middle);
        Proposal candidate = swap.generateProposals(affected).getFirst();
        assertTrue(validator.validateForApproval(candidate).isValid());
        configure(maria, tuesday, List.of(new Period(5)));
        assertFalse(validator.validateForApproval(candidate).isValid());
    }

    @Test
    void compactionChecksMovedTeacherButCancellationNeedsNoWorkingHours() {
        addPartner(monday);
        lessons.save(new Lesson("L3", monday.getDayOfWeek(), elena, math.getSubject(), group, room, early));
        configure(ivan, monday, late);
        List<Proposal> options = cancellation.generateProposals(affected);
        assertEquals(1, options.size());
        assertEquals(List.of(ChangeItem.cancel(affected)), options.getFirst().getChanges());
        assertTrue(validator.validateForApproval(options.getFirst()).isValid());
        configure(ivan, monday, middle);
        options = cancellation.generateProposals(affected);
        assertEquals(2, options.size());
        assertEquals(ivan, options.getLast().getChanges().getLast().getProposedTeacher());
    }

    @Test
    void unrelatedUnconfiguredLessonRemainsOnTimetableAndDoesNotBlockGenerator() {
        lessons.save(new Lesson("L3", monday.getDayOfWeek(), elena, math.getSubject(), group, room, early));
        configure(ivan, monday, middle);
        List<Proposal> results = generator.generateProposals(affected);
        assertEquals(2, results.size());
        assertEquals(ChangeType.SUBSTITUTE, results.getFirst().getChanges().getFirst().getType());
        assertEquals(ChangeType.CANCEL, results.getLast().getChanges().getFirst().getType());
        assertEquals(elena, timetable.getTimetable(monday).getFirst().getTeacher());
        configure(ivan, monday, List.of());
        assertEquals(1, generator.generateProposals(affected).size());
        assertEquals(2, timetable.getTimetable(monday).size());
    }

    @Test
    void changedWorkingHoursBlockApprovalAndLeaveProposalPending() {
        configure(ivan, monday, middle);
        NotificationService notifications = new NotificationService(proposals,
                new InMemoryStudentRepository(), new InMemoryNotificationRepository());
        ProposalApprovalService review = new ProposalApprovalService(proposals, validator, notifications);
        Proposal candidate = substitution.generateProposals(affected).getFirst();
        review.savePending(candidate);
        configure(ivan, monday, List.of(new Period(3)));
        try {
            review.approve(candidate.getId());
            fail("Approval should recheck the substitute's working hours");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("working hours"));
            assertTrue(expected.getMessage().contains("Ivan"));
        }
        assertEquals(ProposalStatus.PENDING, proposals.findById(candidate.getId()).getStatus());
        assertTrue(timetable.isUnchanged(affected));
    }

    @Test
    void generationAndValidationLeaveAllRepositoriesUnchanged() {
        addPartner(monday);
        configure(ivan, monday, middle);
        configure(maria, monday, late);
        List<TeacherAvailability> entries = hours.findAll();
        List<Lesson> weekly = lessons.findAll();
        Absence absence = new Absence("A1", maria, monday, middle);
        absences.save(absence);
        List<Proposal> results = generator.generateProposals(affected);
        assertEquals(3, results.size());
        for (Proposal proposal : results) {
            assertTrue(validator.validateForApproval(proposal).isValid());
            assertEquals(ProposalStatus.PENDING, proposal.getStatus());
        }
        assertEquals(2, hours.findAll().size());
        for (TeacherAvailability entry : entries) {
            assertSame(entry, hours.findByTeacherAndDayOfWeek(entry.getTeacher(), entry.getDayOfWeek()));
        }
        assertEquals(List.of(maria, ivan), teachers.findAll());
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(weekly, lessons.findAll());
        assertTrue(proposals.findAll().isEmpty());
        assertTrue(timetable.isUnchanged(affected));
    }
}
