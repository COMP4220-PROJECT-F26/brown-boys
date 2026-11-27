package ca.uwindsor.studyplanner.rescue;

import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.*;
import org.junit.Test;
import java.time.*;
import java.util.*;
import static org.junit.Assert.*;

public class RescueEngineTest {
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);
    private static final LocalDateTime NOW = LocalDateTime.of(MONDAY, LocalTime.of(9, 0));

    private EnumMap<DayOfWeek, Availability> weekWindows() {
        EnumMap<DayOfWeek, Availability> windows = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            windows.put(day, new Availability(day, LocalTime.of(10, 0), LocalTime.of(12, 0), false));
        }
        return windows;
    }

    private StudySession completed(WorkItem w, LocalDateTime start, int minutes) {
        return StudySession.planned(w.id(), start, minutes).withStatus(SessionStatus.COMPLETED);
    }

    private RescueResult run(List<WorkItem> work, List<StudySession> history,
                             EnumMap<DayOfWeek, Availability> windows, LocalDateTime now) {
        return RescueEngine.rescue(work, history, windows, MONDAY, now, 30);
    }

    @Test public void completedSessionIsPreservedAndCountedOnlyOnce() {
        WorkItem task = WorkItem.create("COMP", "Testing", MONDAY.plusDays(4), 90, 3);
        StudySession done = completed(task, MONDAY.atTime(10, 0), 30);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(12, 0), true));
        RescueResult r = run(List.of(task), List.of(done), windows, NOW);
        assertTrue(r.sessions().contains(done));
        assertEquals(60, r.scheduledMinutes());
        assertEquals(0, r.totalRemainingMinutes());
        assertEquals(30, r.sessions().stream().filter(s -> s.status() == SessionStatus.COMPLETED)
                .mapToInt(StudySession::minutes).sum());
        assertTrue(r.sessions().stream().filter(s -> s.status() == SessionStatus.PLANNED)
                .noneMatch(s -> s.overlaps(done)));
    }

    @Test public void missedHistoryIsRetainedAndRescueDoesNotDoubleCount() {
        WorkItem task = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(3), 60, 2);
        StudySession missed = StudySession.planned(task.id(), MONDAY.atTime(9, 0), 60)
                .withStatus(SessionStatus.MISSED);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.TUESDAY, new Availability(DayOfWeek.TUESDAY,
                LocalTime.of(10, 0), LocalTime.of(12, 0), true));
        LocalDateTime tuesdayNow = MONDAY.plusDays(1).atTime(9, 0);
        RescueResult first = run(List.of(task), List.of(missed), windows, tuesdayNow);
        RescueResult second = run(List.of(task), first.sessions(), windows, tuesdayNow);
        assertEquals(60, first.scheduledMinutes());
        assertTrue(first.sessions().contains(missed));
        assertEquals(first.sessions(), second.sessions());
        assertEquals(3, second.sessions().size());
    }

    @Test public void neverSchedulesOnOrAfterExamDay() {
        WorkItem task = WorkItem.create("Physics", "Review", MONDAY.plusDays(1), 120, 1);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(11, 0), true));
        RescueResult result = run(List.of(task), List.of(), windows, NOW);
        assertEquals(60, result.scheduledMinutes());
        assertEquals(60, result.totalRemainingMinutes());
        assertTrue(result.sessions().stream().allMatch(s -> s.startsAt().toLocalDate().isBefore(task.examDate())));
    }

    @Test public void completedTimeBlocksAreNotOverwritten() {
        WorkItem task = WorkItem.create("COMP", "Java", MONDAY.plusDays(3), 120, 3);
        WorkItem other = WorkItem.create("PHYS", "Lab", MONDAY.plusDays(3), 30, 2);
        StudySession existing = completed(other, MONDAY.atTime(10, 30), 30);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(11, 0), true));
        RescueResult result = run(List.of(task, other), List.of(existing), windows, NOW);
        assertEquals(30, result.scheduledMinutes());
        assertTrue(result.sessions().stream().filter(s -> s.status() == SessionStatus.PLANNED)
                .noneMatch(s -> s.overlaps(existing)));
    }

    @Test public void earlierExamHasPriorityOverLowConfidence() {
        WorkItem near = WorkItem.create("COMP", "Near exam", MONDAY.plusDays(1), 60, 5);
        WorkItem later = WorkItem.create("ELEC", "Low confidence", MONDAY.plusDays(4), 60, 1);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(11, 0), true));
        RescueResult result = run(List.of(later, near), List.of(), windows, NOW);
        assertEquals(60, result.scheduledMinutes());
        assertTrue(result.sessions().stream().allMatch(s -> s.workId().equals(near.id())));
    }

    @Test public void sameExamPrioritizesLowerConfidence() {
        WorkItem strong = WorkItem.create("COMP", "Strong", MONDAY.plusDays(2), 60, 5);
        WorkItem weak = WorkItem.create("COMP", "Needs practice", MONDAY.plusDays(2), 60, 1);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(11, 0), true));
        RescueResult result = run(List.of(strong, weak), List.of(), windows, NOW);
        assertTrue(result.sessions().stream().allMatch(s -> s.workId().equals(weak.id())));
    }

    @Test public void neverReschedulesIntoPastTime() {
        WorkItem task = WorkItem.create("COMP", "Java", MONDAY.plusDays(1), 60, 2);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(11, 0), true));
        LocalDateTime current = MONDAY.atTime(10, 37);
        RescueResult result = run(List.of(task), List.of(), windows, current);
        assertEquals(20, result.scheduledMinutes());
        assertEquals(40, result.totalRemainingMinutes());
        assertTrue(result.sessions().stream().allMatch(s -> !s.startsAt().isBefore(current)));
    }

    @Test public void futureSessionsOutsideChosenWeekRemainUntouched() {
        WorkItem task = WorkItem.create("ELEC", "Review", MONDAY.plusDays(11), 60, 2);
        StudySession future = StudySession.planned(task.id(), MONDAY.plusDays(8).atTime(10, 0), 60);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(12, 0), true));
        RescueResult result = run(List.of(task), List.of(future), windows, NOW);
        assertEquals(List.of(future), result.sessions());
        assertEquals(0, result.totalRemainingMinutes());
    }

    @Test public void replacesOldPlansWithoutDuplicating() {
        WorkItem task = WorkItem.create("COMP", "Java", MONDAY.plusDays(3), 60, 2);
        StudySession original = StudySession.planned(task.id(), MONDAY.atTime(11, 0), 60);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                LocalTime.of(10, 0), LocalTime.of(12, 0), true));
        RescueResult first = run(List.of(task), List.of(original), windows, NOW);
        RescueResult second = run(List.of(task), first.sessions(), windows, NOW);
        assertEquals(1, first.discardedPlannedSessions());
        assertEquals(first.sessions(), second.sessions());
        assertEquals(60, second.scheduledMinutes());
    }

    @Test public void simulatedFutureMissReschedulesOnlyAfterOriginalSessionEnds() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(11), 120, 2);
        LocalDateTime thursdayStart = MONDAY.plusDays(3).atTime(17, 0);
        StudySession simulated = StudySession.planned(goal.id(), thursdayStart, 60)
                .withStatus(SessionStatus.SIMULATED_MISSED);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.THURSDAY, new Availability(DayOfWeek.THURSDAY,
                LocalTime.of(17, 0), LocalTime.of(20, 0), true));
        LocalDateTime wednesday = MONDAY.plusDays(2).atTime(10, 0);
        RescueResult first = run(List.of(goal), List.of(simulated), windows, wednesday);
        RescueResult second = run(List.of(goal), first.sessions(), windows, wednesday);
        assertEquals(first.sessions(), second.sessions());
        assertTrue(first.sessions().contains(simulated));
        assertEquals(120, first.scheduledMinutes());
        assertEquals(0, first.totalRemainingMinutes());
        assertEquals(4, first.sessions().stream().filter(s -> s.status() == SessionStatus.PLANNED).count());
        assertTrue(first.sessions().stream().filter(s -> s.status() == SessionStatus.PLANNED)
                .allMatch(s -> !s.startsAt().isBefore(simulated.endsAt())));
        assertTrue(first.sessions().stream().filter(s -> s.status() == SessionStatus.PLANNED)
                .noneMatch(s -> s.overlaps(simulated)));
    }

    @Test public void legacyFutureMissedStatusAlsoRespectsOriginalEnd() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(10), 60, 2);
        LocalDateTime thursdayStart = MONDAY.plusDays(3).atTime(17, 0);
        StudySession oldSavedMiss = StudySession.planned(goal.id(), thursdayStart, 60)
                .withStatus(SessionStatus.MISSED);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.THURSDAY, new Availability(DayOfWeek.THURSDAY,
                LocalTime.of(17, 0), LocalTime.of(20, 0), true));
        RescueResult result = run(List.of(goal), List.of(oldSavedMiss), windows, NOW);
        assertEquals(60, result.scheduledMinutes());
        assertTrue(result.sessions().contains(oldSavedMiss));
        assertTrue(result.sessions().stream().filter(s -> s.status() == SessionStatus.PLANNED)
                .allMatch(s -> !s.startsAt().isBefore(oldSavedMiss.endsAt())));
    }

    @Test public void insufficientAvailabilityAfterSimulatedMissStaysUnscheduled() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(10), 60, 2);
        StudySession missed = StudySession.planned(goal.id(), MONDAY.plusDays(3).atTime(17, 0), 60)
                .withStatus(SessionStatus.SIMULATED_MISSED);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.THURSDAY, new Availability(DayOfWeek.THURSDAY,
                LocalTime.of(17, 0), LocalTime.of(18, 0), true));
        RescueResult result = run(List.of(goal), List.of(missed), windows, NOW);
        assertEquals(0, result.scheduledMinutes());
        assertEquals(60, result.totalRemainingMinutes());
        assertEquals(List.of(missed), result.sessions());
    }

    @Test public void missedCutoffIsPerGoalNotGlobal() {
        WorkItem otherGoal = WorkItem.create("COMP", "Java", MONDAY.plusDays(4), 30, 3);
        WorkItem missedGoal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(6), 30, 2);
        StudySession simulated = StudySession.planned(missedGoal.id(), MONDAY.plusDays(3).atTime(17, 0), 60)
                .withStatus(SessionStatus.SIMULATED_MISSED);
        EnumMap<DayOfWeek, Availability> windows = weekWindows();
        windows.put(DayOfWeek.THURSDAY, new Availability(DayOfWeek.THURSDAY,
                LocalTime.of(17, 0), LocalTime.of(19, 0), true));
        RescueResult result = run(List.of(otherGoal, missedGoal), List.of(simulated), windows, NOW);
        assertEquals(60, result.scheduledMinutes());
        assertTrue(result.sessions().stream().anyMatch(s -> s.workId().equals(otherGoal.id())
                && s.startsAt().equals(MONDAY.plusDays(3).atTime(17, 0))));
        assertTrue(result.sessions().stream().filter(s -> s.workId().equals(missedGoal.id())
                && s.status() == SessionStatus.PLANNED)
                .allMatch(s -> !s.startsAt().isBefore(simulated.endsAt())));
    }

    @Test(expected = IllegalArgumentException.class)
    public void weekMustStartOnMonday() {
        RescueEngine.rescue(List.of(), List.of(), weekWindows(), MONDAY.plusDays(1), NOW, 30);
    }
}
