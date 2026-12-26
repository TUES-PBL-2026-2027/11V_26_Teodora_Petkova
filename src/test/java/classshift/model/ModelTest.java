package classshift.model;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelTest {
    private Teacher teacher = new Teacher("T1", "Maria Ivanova");
    private Subject subject = new Subject("S1", "Math");
    private SchoolClass schoolClass = new SchoolClass("C1", "11V");
    private Room room = new Room("R1", "201");
    private Period first = new Period(1);
    private Period second = new Period(2);
    private LocalDate date = LocalDate.of(2026, 10, 5);

    private Lesson mondayLesson(List<Period> periods) {
        return new Lesson("L1", DayOfWeek.MONDAY, teacher, subject, schoolClass, room, periods);
    }

    private AffectedLesson required(Lesson lesson) {
        return new AffectedLesson(lesson, date, LessonPriority.REQUIRED);
    }

    @Test
    void doubleLessonRemainsOneWeeklyEntryWithImmutablePeriods() {
        List<Period> periods = new ArrayList<>(List.of(second, first));
        Lesson lesson = mondayLesson(periods);
        periods.clear();

        assertEquals(DayOfWeek.MONDAY, lesson.getDayOfWeek());
        assertEquals(List.of(first, second), lesson.getPeriods());
        try {
            lesson.getPeriods().clear();
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // Expected rejection.
        }
    }

    @Test
    void absenceCanCoverSeparatePeriodsOnOneDate() {
        List<Period> periods = new ArrayList<>(List.of(first, new Period(4)));
        Absence absence = new Absence("A1", teacher, date, periods);
        periods.clear();

        assertEquals(date, absence.getDate());
        assertEquals(teacher, absence.getTeacher());
        assertEquals(List.of(first, new Period(4)), absence.getPeriods());
        try {
            absence.getPeriods().add(second);
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // Expected rejection.
        }
    }

    @Test
    void rejectsInvalidPeriodSelections() {
        assertEquals(1, first.getNumber());
        assertEquals(8, new Period(8).getNumber());
        try {
            new Period(9);
            fail("Period 9 is outside the school day");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Period(0);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            mondayLesson(List.of());
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            mondayLesson(List.of(first, new Period(1)));
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            mondayLesson(Arrays.asList(first, null));
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new Absence("A1", teacher, date, List.of());
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }

    @Test
    void lessonRejectsGapsAnywhereInTheSortedPeriods() {
        try {
            mondayLesson(List.of(first, new Period(3)));
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            mondayLesson(List.of(new Period(4), second, first));
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }

    @Test
    void teacherRequiresAValidIdentifier() {
        try {
            new Teacher(null, "Maria");
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        for (String id : List.of("", " ", "0", "00", "-1", "T 1", " T1", "T1 ", "!!!")) {
            try {
                new Teacher(id, "Maria");
                fail("Expected IllegalArgumentException");
            } catch (IllegalArgumentException expected) {
                // Expected rejection.
            }
        }
        assertEquals("T-12", new Teacher("T-12", "Maria").getId());
        assertEquals("12", new Teacher("12", "Maria").getId());
    }

    @Test
    void proposedPeriodsPreserveDurationAndCannotBeModified() {
        Lesson lesson = mondayLesson(List.of(first, second, new Period(3)));
        ChangeItem change = ChangeItem.move(required(lesson), date, room, new Period(5));
        assertEquals(List.of(new Period(5), new Period(6), new Period(7)), change.getProposedPeriods());
        try {
            change.getProposedPeriods().clear();
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // Expected rejection.
        }
        assertEquals(List.of(first, second, new Period(3)), lesson.getPeriods());
    }

    @Test
    void changeRejectsAStartThatWouldOverflowTheFinalPeriod() {
        Period last = new Period(8);
        Lesson single = mondayLesson(List.of(first));
        assertEquals(List.of(last), ChangeItem.move(required(single), date, room, last).getProposedPeriods());
        Lesson longer = mondayLesson(List.of(first, second));
        try {
            ChangeItem.move(required(longer), date, room, last);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }

    @Test
    void proposalKeepsTheWholeLessonAndProtectsItsChanges() {
        Lesson lesson = mondayLesson(List.of(first, second));
        Teacher substitute = new Teacher("T2", "Ivan Petrov");
        ChangeItem change = ChangeItem.substitute(required(lesson), substitute, date, new Room("R2", "202"), second);
        List<ChangeItem> changes = new ArrayList<>(List.of(change));
        Proposal proposal = new Proposal("P1", date, changes);
        changes.clear();

        assertEquals(List.of(change), proposal.getChanges());
        assertSame(lesson, change.getLesson());
        assertEquals(substitute, change.getProposedTeacher());
        assertEquals(second, change.getProposedStartingPeriod());
        assertEquals(List.of(second, new Period(3)), change.getProposedPeriods());
        assertEquals(teacher, lesson.getTeacher());
        assertEquals(room, lesson.getRoom());
        try {
            proposal.getChanges().clear();
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // Expected rejection.
        }
        try {
            new Proposal("P1", date, List.of());
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }

    @Test
    void notificationRequiresARecipientAndDeliveryStatus() {
        Student student = new Student("student@school.bg", schoolClass);
        ChangeItem change = ChangeItem.move(required(mondayLesson(List.of(first))), date, room, second);
        Proposal proposal = new Proposal("P1", date, List.of(change));
        proposal.approve();
        Notification notification = new Notification("N1", proposal, student);
        assertEquals(NotificationStatus.PENDING, notification.getStatus());
        notification.markAsSent();

        assertSame(proposal, notification.getProposal());
        assertSame(student, notification.getStudent());
        assertEquals(NotificationStatus.SENT, notification.getStatus());
        try {
            new Notification("N1", proposal, null);
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new Notification("N1", null, student);
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
    }

    @Test
    void rejectsMissingFieldsAndMalformedEmail() {
        try {
            new Teacher(" ", "Maria Ivanova");
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Room("R1", " ");
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Student("student@", schoolClass);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Student("student@school.bg", null);
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new Absence("A1", teacher, null, List.of(first));
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            new Lesson("L1", DayOfWeek.MONDAY, null, subject, schoolClass, room, List.of(first));
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
    }

    @Test
    void entitiesUseStableIdentifiers() {
        Lesson original = mondayLesson(List.of(first, second));
        Lesson copy = new Lesson("L1", DayOfWeek.FRIDAY, teacher, subject, schoolClass, room, List.of(first));
        Lesson different = new Lesson("L2", DayOfWeek.MONDAY, teacher, subject, schoolClass, room,
                List.of(first, second));
        assertEquals(original, copy);
        assertEquals(original.hashCode(), copy.hashCode());
        assertNotEquals(original, different);
        assertEquals(teacher, new Teacher("T1", "Maria Petrova"));
        assertEquals(subject, new Subject("S1", "Mathematics"));
        assertEquals(room, new Room("R1", "Lab"));
        SchoolClass renamed = new SchoolClass("C1", "12V");
        assertEquals(schoolClass, renamed);
        assertEquals(new Student("a@school.bg", schoolClass),
                new Student("a@school.bg", new SchoolClass("C2", "11A")));
        assertEquals(new Absence("A1", teacher, date, List.of(first)),
                new Absence("A1", teacher, date, List.of(second)));
    }

    @Test
    void invalidIdsAreRejectedAcrossModels() {
        try {
            new Subject("", "Math");
            fail("Empty ID");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Room("-1", "Lab");
            fail("Negative ID");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new SchoolClass(" ", "11V");
            fail("Blank ID");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Lesson("0", DayOfWeek.MONDAY, teacher, subject, schoolClass, room, List.of(first));
            fail("Zero ID");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Absence("A 1", teacher, date, List.of(first));
            fail("Space in ID");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        Proposal valid = pendingProposal();
        try {
            new Proposal("!", date, valid.getChanges());
            fail("Invalid proposal ID");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            new Notification("", valid, new Student("a@school.bg", schoolClass));
            fail("Empty notification ID");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }

    private Proposal pendingProposal() {
        ChangeItem change = ChangeItem.move(required(mondayLesson(List.of(first))), date, room, second);
        return new Proposal("P1", date, List.of(change));
    }

    @Test
    void proposalDecisionsArePermanentAndKeepIdentity() {
        for (ProposalStatus decision : List.of(ProposalStatus.APPROVED, ProposalStatus.REJECTED)) {
            Proposal proposal = pendingProposal();
            assertEquals(ProposalStatus.PENDING, proposal.getStatus());
            if (decision == ProposalStatus.APPROVED) {
                proposal.approve();
            } else {
                proposal.reject();
            }
            try {
                proposal.approve();
                fail("Already decided");
            } catch (IllegalStateException expected) {
                assertEquals(decision, proposal.getStatus());
            }
            try {
                proposal.reject();
                fail("Already decided");
            } catch (IllegalStateException expected) {
                assertEquals(decision, proposal.getStatus());
            }
            assertEquals(pendingProposal(), proposal);
            assertEquals(pendingProposal().hashCode(), proposal.hashCode());
        }
    }

    @Test
    void notificationResultsArePermanentAndKeepIdentity() {
        Student student = new Student("student@school.bg", schoolClass);
        Proposal proposal = pendingProposal();
        proposal.approve();
        for (NotificationStatus result : List.of(NotificationStatus.SENT, NotificationStatus.FAILED)) {
            Notification notification = new Notification("N1", proposal, student);
            Notification copy = new Notification("N1", proposal, student);
            if (result == NotificationStatus.SENT) {
                notification.markAsSent();
            } else {
                notification.markAsFailed();
            }
            try {
                notification.markAsSent();
                fail("Already processed");
            } catch (IllegalStateException expected) {
                assertEquals(result, notification.getStatus());
            }
            try {
                notification.markAsFailed();
                fail("Already processed");
            } catch (IllegalStateException expected) {
                assertEquals(result, notification.getStatus());
            }
            assertEquals(copy, notification);
            assertEquals(copy.hashCode(), notification.hashCode());
        }
    }

    @Test
    void moveToAnotherDatePreservesWeeklyLesson() {
        Lesson lesson = mondayLesson(List.of(first, second));
        Room lab = new Room("R2", "Lab");
        ChangeItem move = ChangeItem.move(required(lesson), date.plusDays(1), lab, new Period(7));
        assertEquals(ChangeType.MOVE, move.getType());
        assertEquals(date, move.getOriginalDate());
        assertEquals(date.plusDays(1), move.getProposedDate());
        assertEquals(List.of(new Period(7), new Period(8)), move.getProposedPeriods());
        assertSame(teacher, move.getProposedTeacher());
        assertSame(lab, move.getProposedRoom());
        assertSame(lesson, move.getLesson());
        assertEquals(DayOfWeek.MONDAY, lesson.getDayOfWeek());
        assertSame(room, lesson.getRoom());
        assertEquals(List.of(first, second), lesson.getPeriods());
    }

    @Test
    void originalDateMustMatchTheWeeklyLesson() {
        try {
            new AffectedLesson(mondayLesson(List.of(first)), date.plusDays(1), LessonPriority.OPTIONAL);
            fail("Tuesday is not Monday");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }

    @Test
    void priorityAppliesOnlyToOneOccurrence() {
        Lesson math = mondayLesson(List.of(first, second));
        AffectedLesson nextWeek = new AffectedLesson(math, date.plusWeeks(1), LessonPriority.OPTIONAL);
        ChangeItem cancellation = ChangeItem.cancel(nextWeek);
        assertEquals(LessonPriority.OPTIONAL, cancellation.getPriority());
        assertEquals(date.plusWeeks(1), cancellation.getOriginalDate());
        assertNull(cancellation.getProposedDate());
        assertNull(cancellation.getProposedTeacher());
        assertNull(cancellation.getProposedRoom());
        assertNull(cancellation.getProposedStartingPeriod());
        assertTrue(cancellation.getProposedPeriods().isEmpty());
        assertEquals(ChangeItem.cancel(nextWeek), cancellation);
        try {
            ChangeItem.cancel(required(math));
            fail("A required lesson cannot be cancelled");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }

    @Test
    void proposalCombinesCancellationAndMoveWithoutSplittingLessons() {
        Lesson math = mondayLesson(List.of(new Period(3), new Period(4)));
        Teacher languageTeacher = new Teacher("T2", "Elena Petrova");
        Lesson bulgarian = new Lesson("L2", DayOfWeek.MONDAY, languageTeacher,
                new Subject("S2", "Bulgarian"), schoolClass, room, List.of(new Period(7), new Period(8)));

        ChangeItem cancel = ChangeItem.cancel(new AffectedLesson(math, date, LessonPriority.PREFERRED));
        ChangeItem move = ChangeItem.move(required(bulgarian), date, room, new Period(3));
        Proposal proposal = new Proposal("P2", date.minusDays(1), List.of(cancel, move));

        assertEquals(List.of(cancel, move), proposal.getChanges());
        assertEquals(ChangeType.CANCEL, cancel.getType());
        assertEquals(math.getPeriods(), move.getProposedPeriods());
        assertEquals(List.of(new Period(7), new Period(8)), bulgarian.getPeriods());
        assertEquals(ProposalStatus.PENDING, proposal.getStatus());
    }

    @Test
    void proposalCanIncludeDifferentDatesAndSubstitution() {
        Lesson math = mondayLesson(List.of(first, second));
        Teacher substitute = new Teacher("T2", "Ivan Petrov");
        ChangeItem change = ChangeItem.substitute(required(math), substitute, date.plusDays(1), room, first);
        AffectedLesson next = new AffectedLesson(math, date.plusWeeks(1), LessonPriority.OPTIONAL);
        Proposal proposal = new Proposal("P3", date.minusDays(1), List.of(change, ChangeItem.cancel(next)));
        assertEquals(date.minusDays(1), proposal.getDate());
        assertEquals(ChangeType.SUBSTITUTE, change.getType());
        assertEquals(date.plusDays(1), change.getProposedDate());
        assertEquals(math.getPeriods(), change.getProposedPeriods());
        assertEquals(date.plusWeeks(1), proposal.getChanges().get(1).getOriginalDate());
        assertSame(teacher, math.getTeacher());
    }

    @Test
    void destinationsMustBeCompleteAndFitTheDay() {
        AffectedLesson affected = required(mondayLesson(List.of(first, second)));
        Teacher substitute = new Teacher("T2", "Ivan Petrov");
        try {
            ChangeItem.move(affected, null, room, first);
            fail("Missing date");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            ChangeItem.move(affected, date, null, first);
            fail("Missing room");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            ChangeItem.substitute(affected, null, date, room, first);
            fail("Missing substitute");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            ChangeItem.substitute(affected, substitute, date, room, null);
            fail("Missing starting period");
        } catch (NullPointerException expected) {
            // Expected rejection.
        }
        try {
            ChangeItem.substitute(affected, teacher, date, room, first);
            fail("Same teacher");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
        try {
            ChangeItem.substitute(affected, substitute, date, room, new Period(8));
            fail("Would end after period 8");
        } catch (IllegalArgumentException expected) {
            // Expected rejection.
        }
    }
}
