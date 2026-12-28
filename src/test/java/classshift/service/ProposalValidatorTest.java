package classshift.service;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.InMemoryAbsenceRepository;
import classshift.repository.memory.InMemoryLessonRepository;
import classshift.repository.memory.InMemoryProposalRepository;
import classshift.repository.memory.InMemoryTeacherAvailabilityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProposalValidatorTest {
    private final LocalDate monday = LocalDate.of(2026, 10, 5);
    private final LocalDate tuesday = monday.plusDays(1);
    private final Teacher maria = new Teacher("T1", "Maria");
    private final Teacher ivan = new Teacher("T2", "Ivan");
    private final Teacher elena = new Teacher("T3", "Elena");
    private final Room room = new Room("R1", "201");
    private final Room lab = new Room("R2", "Lab");
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final SchoolClass other = new SchoolClass("C2", "11A");
    private final Period third = new Period(3);
    private final Period seventh = new Period(7);
    private final List<Period> early = List.of(third, new Period(4));
    private final List<Period> late = List.of(seventh, new Period(8));
    private final Lesson math = new Lesson("L1", DayOfWeek.MONDAY, maria, new Subject("S1", "Math"),
            group, room, early);
    private final Lesson language = new Lesson("L2", DayOfWeek.MONDAY, ivan, new Subject("S2", "Bulgarian"),
            group, room, late);
    private final AffectedLesson a = new AffectedLesson(math, monday, LessonPriority.OPTIONAL);
    private final AffectedLesson b = new AffectedLesson(language, monday, LessonPriority.REQUIRED);
    private final ChangeItem cancel = ChangeItem.cancel(a);
    private final ChangeItem earlier = ChangeItem.move(b, monday, room, third);
    private final ChangeItem substitute = ChangeItem.substitute(a, elena, monday, room, third);

    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability);

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, maria, ivan, elena);
        lessons.save(math);
        lessons.save(language);
    }

    private Proposal proposal(ChangeItem... changes) {
        return new Proposal("P", monday.minusDays(2), List.of(changes));
    }

    private void approve(ChangeItem change) {
        Proposal approved = new Proposal("Approved", monday.minusDays(3), List.of(change));
        approved.approve();
        proposals.save(approved);
    }

    private void assertError(ValidationResult result, String text) {
        assertFalse(result.isValid());
        assertTrue(result.getErrors().toString().contains(text), result.getErrors().toString());
    }

    private void addTuesdayLesson(Teacher teacher, Room location, SchoolClass schoolClass) {
        lessons.save(new Lesson("L3", DayOfWeek.TUESDAY, teacher, language.getSubject(),
                schoolClass, location, early));
    }

    @Test
    void singleSubstitutionIsValid() {
        assertTrue(validator.validate(proposal(substitute)).isValid());
    }

    @Test
    void optionalCancellationIsValid() {
        assertTrue(validator.validate(proposal(cancel)).isValid());
    }

    @Test
    void cancellationFreesBothPeriodsRegardlessOfOrder() {
        assertFalse(validator.validate(proposal(earlier)).isValid());
        assertTrue(validator.validate(proposal(cancel, earlier)).isValid());
        assertTrue(validator.validate(proposal(earlier, cancel)).isValid());
    }

    @Test
    void sameDaySwapFreesBothOriginalSlots() {
        ChangeItem later = ChangeItem.move(a, monday, room, seventh);
        assertTrue(validator.validate(proposal(later, earlier)).isValid());
        assertTrue(validator.validate(proposal(earlier, later)).isValid());
    }

    @Test
    void crossDateSwapFreesTeacherRoomAndClass() {
        addTuesdayLesson(maria, room, group);
        AffectedLesson c = new AffectedLesson(lessons.findById("L3"), tuesday, LessonPriority.PREFERRED);
        ChangeItem toTuesday = ChangeItem.move(a, tuesday, room, third);
        ChangeItem toMonday = ChangeItem.move(c, monday, room, third);
        assertTrue(validator.validate(proposal(toTuesday, toMonday)).isValid());
        assertTrue(validator.validate(proposal(toMonday, toTuesday)).isValid());
    }

    @Test
    void twoDestinationsConflictInEitherOrderWithIdenticalErrors() {
        ChangeItem first = ChangeItem.move(a, tuesday, lab, third);
        ChangeItem second = ChangeItem.substitute(b, maria, tuesday, lab, new Period(4));
        ValidationResult forward = validator.validate(proposal(first, second));
        ValidationResult reverse = validator.validate(proposal(second, first));
        assertError(forward, "Teacher conflict");
        assertError(forward, "Room conflict");
        assertError(forward, "School class conflict");
        assertEquals(3, forward.getErrors().size());
        assertEquals(forward.getErrors(), reverse.getErrors());
        assertEquals(forward.isValid(), reverse.isValid());
    }

    @Test
    void unchangedTeacherConflict() {
        addTuesdayLesson(maria, lab, other);
        assertError(validator.validate(proposal(ChangeItem.move(a, tuesday, room, third))), "Teacher conflict");
    }

    @Test
    void unchangedRoomConflict() {
        addTuesdayLesson(elena, room, other);
        assertError(validator.validate(proposal(ChangeItem.move(a, tuesday, room, third))), "Room conflict");
    }

    @Test
    void unchangedClassConflict() {
        addTuesdayLesson(elena, lab, group);
        assertError(validator.validate(proposal(ChangeItem.move(a, tuesday, room, third))), "School class conflict");
    }

    @Test
    void absenceInLastDestinationPeriodBlocksMove() {
        absences.save(new Absence("A", maria, tuesday, List.of(new Period(8))));
        assertError(validator.validate(proposal(ChangeItem.move(a, tuesday, lab, seventh))), "absent");
    }

    @Test
    void absentSubstituteIsRejected() {
        absences.save(new Absence("A", elena, monday, List.of(third)));
        assertError(validator.validate(proposal(substitute)), "absent");
    }

    @Test
    void oneOverlappingPeriodBlocksDoubleLesson() {
        ChangeItem partial = ChangeItem.move(a, monday, lab, new Period(6));
        assertError(validator.validate(proposal(partial)), "School class conflict");
    }

    @Test
    void duplicateCancellationIsRejected() {
        assertError(validator.validate(proposal(cancel, cancel)), "Multiple changes");
    }

    @Test
    void duplicateIdentityIgnoresPriorityAndObjectReference() {
        Lesson copy = new Lesson("L1", DayOfWeek.MONDAY, maria, math.getSubject(), group, room, early);
        AffectedLesson required = new AffectedLesson(copy, monday, LessonPriority.REQUIRED);
        ChangeItem move = ChangeItem.move(required, tuesday, room, third);
        assertTrue(validator.validate(proposal(move)).isValid());
        assertError(validator.validate(proposal(cancel, move)), "Multiple changes");
    }

    @Test
    void sameWeeklyLessonOnDifferentDatesHasDistinctOccurrences() {
        AffectedLesson next = new AffectedLesson(math, monday.plusWeeks(1), LessonPriority.OPTIONAL);
        assertTrue(validator.validate(proposal(cancel, ChangeItem.cancel(next))).isValid());
        assertError(validator.validate(proposal(ChangeItem.move(a, next.getOriginalDate(), room, third))),
                "Room conflict");
    }

    @Test
    void approvedIncomingLessonBlocksDestination() {
        approve(ChangeItem.move(b, tuesday, lab, seventh));
        assertError(validator.validate(proposal(ChangeItem.move(a, tuesday, lab, seventh))), "Room conflict");
    }

    @Test
    void approvedCancellationFreesDestination() {
        approve(cancel);
        assertTrue(validator.validate(proposal(earlier)).isValid());
    }

    @Test
    void alreadySubstitutedOriginalIsRejected() {
        approve(substitute);
        assertError(validator.validate(proposal(cancel)), "changed lesson");
    }

    @Test
    void movedOriginalCannotBeChangedAgain() {
        approve(ChangeItem.move(a, tuesday, lab, third));
        assertError(validator.validate(proposal(substitute)), "changed lesson");
    }

    @Test
    void staleLessonWithSameIdIsRejected() {
        lessons.save(new Lesson("L1", DayOfWeek.MONDAY, maria, math.getSubject(), group, lab, early));
        assertError(validator.validate(proposal(cancel)), "changed lesson");
    }

    @Test
    void nonPendingProposalsAreRejected() {
        Proposal approved = proposal(cancel);
        approved.approve();
        Proposal rejected = proposal(cancel);
        rejected.reject();
        assertError(validator.validate(approved), "pending");
        assertError(validator.validate(rejected), "pending");
    }

    @Test
    void unrelatedAbsentTeacherDoesNotBlockSubstitution() {
        absences.save(new Absence("A", ivan, monday, late));
        assertTrue(validator.validate(proposal(substitute)).isValid());
    }

    @Test
    void gapsAndLateFinishAreAllowed() {
        assertTrue(validator.validate(proposal(ChangeItem.move(a, tuesday, lab, seventh))).isValid());
    }

    @Test
    void validationLeavesStoredDataAndCandidateUntouched() {
        approve(ChangeItem.move(b, tuesday, lab, seventh));
        Proposal approved = proposals.findById("Approved");
        Proposal pending = proposal(substitute);
        Absence absence = new Absence("A", maria, monday, early);
        absences.save(absence);
        assertTrue(validator.validate(pending).isValid());
        assertEquals(ProposalStatus.PENDING, pending.getStatus());
        assertEquals(List.of(substitute), pending.getChanges());
        assertEquals(List.of(approved), proposals.findAll());
        assertSame(approved, proposals.findById("Approved"));
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(math, language), lessons.findAll());
        assertSame(math, lessons.findById("L1"));
        assertEquals(early, math.getPeriods());
        assertEquals(maria, timetable.getTimetable(monday).get(0).getTeacher());
        assertEquals(lab, timetable.getTimetable(tuesday).get(0).getRoom());
    }

    @Test
    void errorsAreCopiedAndReadOnly() {
        List<String> errors = new ArrayList<>(List.of("Conflict"));
        ValidationResult result = new ValidationResult(errors);
        errors.clear();
        assertFalse(result.isValid());
        try {
            result.getErrors().clear();
            fail("Expected immutable errors");
        } catch (UnsupportedOperationException expected) {
            assertEquals(List.of("Conflict"), result.getErrors());
        }
    }

    @Test
    void ambiguousApprovedTimetableReturnsValidationError() {
        approve(cancel);
        Proposal conflicting = proposal(substitute);
        conflicting.approve();
        proposals.save(conflicting);
        assertError(validator.validate(proposal(earlier)), "Multiple approved changes");
    }

    private ProposalValidator validatorOn(LocalDate today) {
        ZoneId zone = ZoneId.of("Europe/Sofia");
        Clock clock = Clock.fixed(today.atStartOfDay(zone).toInstant(), zone);
        return new ProposalValidator(timetable, availability, clock);
    }

    @Test
    void approvalRechecksNewAbsenceDuringSecondPeriod() {
        ProposalValidator check = validatorOn(monday);
        Proposal candidate = proposal(substitute);
        assertTrue(check.validateForApproval(candidate).isValid());
        absences.save(new Absence("A1", elena, monday, List.of(new Period(4))));
        assertError(check.validateForApproval(candidate), "Elena is absent");
        assertEquals(ProposalStatus.PENDING, candidate.getStatus());
    }

    @Test
    void pendingAlternativesCoexistUntilOneIsApproved() {
        ProposalValidator check = validatorOn(monday);
        Proposal cover = proposal(substitute);
        Proposal cancellation = new Proposal("P2", monday, List.of(cancel));
        proposals.save(cover);
        proposals.save(cancellation);
        assertTrue(check.validateForApproval(cover).isValid());
        assertTrue(check.validateForApproval(cancellation).isValid());

        cover.approve();
        proposals.save(cover);
        assertError(check.validateForApproval(cancellation), "changed lesson L1");
        assertEquals(ProposalStatus.PENDING, cancellation.getStatus());
    }

    @Test
    void newlyApprovedSubstitutionReservesTeacherRoomAndClassAtDestination() {
        ProposalValidator check = validatorOn(monday);
        Proposal candidate = proposal(ChangeItem.move(a, tuesday, lab, third));
        assertTrue(check.validateForApproval(candidate).isValid());
        approve(ChangeItem.substitute(b, maria, tuesday, lab, third));
        ValidationResult result = check.validateForApproval(candidate);
        assertError(result, "Teacher conflict");
        assertError(result, "Room conflict");
        assertError(result, "School class conflict");
    }

    @Test
    void approvalDetectsChangedWeeklyLessonDespiteSameId() {
        ProposalValidator check = validatorOn(monday);
        Proposal candidate = proposal(cancel);
        assertTrue(check.validateForApproval(candidate).isValid());
        lessons.save(new Lesson("L1", DayOfWeek.MONDAY, maria, math.getSubject(), group, lab, early));
        assertError(check.validateForApproval(candidate), "changed lesson L1");
    }

    @Test
    void approvalValidatesCoordinatedChangesTogether() {
        ProposalValidator check = validatorOn(monday);
        assertTrue(check.validateForApproval(proposal(earlier, cancel)).isValid());
        assertTrue(check.validateForApproval(proposal(cancel, earlier)).isValid());
        addTuesdayLesson(maria, room, group);
        AffectedLesson partner = new AffectedLesson(lessons.findById("L3"), tuesday, LessonPriority.REQUIRED);
        Proposal swap = proposal(ChangeItem.move(a, tuesday, room, third),
                ChangeItem.move(partner, monday, room, third));
        assertTrue(check.validateForApproval(swap).isValid());
    }

    @Test
    void approvalUsesCurrentLocalDateEvenWhenDestinationIsStillUpcoming() {
        Proposal candidate = proposal(ChangeItem.move(a, tuesday.plusDays(1), lab, third));
        assertTrue(validatorOn(monday).validateForApproval(candidate).isValid());
        ValidationResult expired = validatorOn(tuesday).validateForApproval(candidate);
        assertError(expired, "past");
        assertError(expired, monday.toString());
        assertError(validatorOn(tuesday).validateForApproval(proposal(cancel)), "past");
    }

    @Test
    void approvalChecksPastAndWeekendDestinationsEvenWithValidSource() {
        ProposalValidator check = validatorOn(monday);
        Proposal past = proposal(ChangeItem.move(a, monday.minusDays(3), lab, third));
        assertError(check.validateForApproval(past), "past");
        for (LocalDate day : List.of(monday.plusDays(5), monday.plusDays(6))) {
            Proposal weekend = proposal(ChangeItem.move(a, day, lab, third));
            ValidationResult result = check.validateForApproval(weekend);
            assertError(result, "weekend");
            assertError(result, day.toString());
        }
    }

    @Test
    void weekendCancellationCannotBeApproved() {
        LocalDate saturday = monday.plusDays(5);
        Lesson weekend = new Lesson("L4", DayOfWeek.SATURDAY, maria, math.getSubject(), group, room, early);
        lessons.save(weekend);
        AffectedLesson source = new AffectedLesson(weekend, saturday, LessonPriority.OPTIONAL);
        assertError(validatorOn(monday).validateForApproval(proposal(ChangeItem.cancel(source))), "weekend");
    }

    @Test
    void approvalRequiresPendingStatus() {
        ProposalValidator check = validatorOn(monday);
        Proposal approved = proposal(cancel);
        Proposal rejected = proposal(substitute);
        approved.approve();
        rejected.reject();
        assertError(check.validateForApproval(approved), "pending");
        assertError(check.validateForApproval(rejected), "pending");
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());
        assertEquals(ProposalStatus.REJECTED, rejected.getStatus());
    }

    @Test
    void approvalCheckDoesNotSaveOrApplyChanges() {
        Proposal candidate = proposal(cancel, earlier);
        proposals.save(candidate);
        Absence absence = new Absence("A", maria, monday, early);
        absences.save(absence);
        assertTrue(validatorOn(monday).validateForApproval(candidate).isValid());
        assertEquals(ProposalStatus.PENDING, candidate.getStatus());
        assertEquals(List.of(cancel, earlier), candidate.getChanges());
        assertEquals(List.of(candidate), proposals.findAll());
        assertSame(candidate, proposals.findById("P"));
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(math, language), lessons.findAll());
        assertTrue(timetable.isUnchanged(a));
        assertTrue(timetable.isUnchanged(b));
    }
}
