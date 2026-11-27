package ca.uwindsor.studyplanner.rescue;

import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.*;
import ca.uwindsor.studyplanner.rescue.storage.LocalStorage;
import org.junit.Test;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.junit.Assert.*;

/** Selected rescue must modify only replacement plans belonging to the selected miss. */
public class SelectedRescueTest {
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);
    private static final LocalDateTime NOW = MONDAY.plusDays(2).atTime(10, 0);

    private EnumMap<DayOfWeek, Availability> windows() {
        EnumMap<DayOfWeek, Availability> w = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            w.put(day, new Availability(day, LocalTime.of(17, 0), LocalTime.of(20, 0), false));
        }
        w.put(DayOfWeek.THURSDAY, new Availability(DayOfWeek.THURSDAY,
                LocalTime.of(17, 0), LocalTime.of(20, 0), true));
        w.put(DayOfWeek.FRIDAY, new Availability(DayOfWeek.FRIDAY,
                LocalTime.of(17, 0), LocalTime.of(20, 0), true));
        return w;
    }
    private StudySession missed(WorkItem goal) {
        return StudySession.planned(goal.id(), MONDAY.plusDays(3).atTime(17, 0), 60)
                .withStatus(SessionStatus.SIMULATED_MISSED);
    }
    private RescueResult run(List<WorkItem> goals, List<StudySession> sessions,
                             EnumMap<DayOfWeek, Availability> windows, String sourceId) {
        return RescueEngine.rescueSelected(goals, sessions, windows, MONDAY, NOW, 30, sourceId);
    }

    @Test public void onlyChosenMissedBlockIsRescuedAndOtherCourseIsUntouched() {
        WorkItem elec = WorkItem.create("ELEC", "Circuit practice", MONDAY.plusDays(9), 120, 2);
        WorkItem math = WorkItem.create("MATH", "Integration", MONDAY.plusDays(8), 90, 2);
        StudySession source = missed(elec);
        StudySession mathPlan = StudySession.planned(math.id(), MONDAY.plusDays(3).atTime(18, 0), 30);
        StudySession mathSecond = StudySession.planned(math.id(), MONDAY.plusDays(4).atTime(19, 0), 30);
        RescueResult result = run(List.of(elec, math), List.of(source, mathPlan, mathSecond), windows(), source.id());
        assertEquals(60, result.scheduledMinutes());
        assertTrue(result.sessions().contains(mathPlan));
        assertTrue(result.sessions().contains(mathSecond));
        assertTrue(result.sessions().contains(source));
        assertEquals(2, result.sessions().stream().filter(s -> source.id().equals(s.sourceMissedSessionId())).count());
        assertTrue(result.sessions().stream().filter(s -> source.id().equals(s.sourceMissedSessionId()))
                .allMatch(s -> !s.startsAt().isBefore(source.endsAt()) && !s.overlaps(mathPlan)));
        assertEquals(0, result.discardedPlannedSessions());
    }

    @Test public void secondClickDoesNotCreateNewRowsOrMoveOtherSessions() {
        WorkItem a = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(8), 150, 2);
        WorkItem b = WorkItem.create("MATH", "Practice", MONDAY.plusDays(8), 45, 2);
        StudySession source = missed(a);
        StudySession unrelated = StudySession.planned(b.id(), MONDAY.plusDays(4).atTime(17, 0), 45);
        RescueResult first = run(List.of(a, b), List.of(source, unrelated), windows(), source.id());
        RescueResult second = run(List.of(a, b), first.sessions(), windows(), source.id());
        assertEquals(first.sessions(), second.sessions());
        assertEquals(2, second.discardedPlannedSessions());
        assertTrue(second.sessions().contains(unrelated));
    }

    @Test public void completedLinkedReplacementIsPreservedAndNeverDoubleCounted() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(8), 120, 2);
        StudySession missed = missed(goal);
        RescueResult first = run(List.of(goal), List.of(missed), windows(), missed.id());
        StudySession firstPlan = first.sessions().stream().filter(s -> s.status() == SessionStatus.PLANNED)
                .findFirst().orElseThrow();
        StudySession done = firstPlan.withStatus(SessionStatus.COMPLETED);
        List<StudySession> withDone = new ArrayList<>(first.sessions());
        withDone.set(withDone.indexOf(firstPlan), done);
        RescueResult second = run(List.of(goal), withDone, windows(), missed.id());
        assertTrue(second.sessions().contains(done));
        assertEquals(30, second.scheduledMinutes());
        assertEquals(0, second.totalRemainingMinutes());
        RescueResult third = run(List.of(goal), second.sessions(), windows(), missed.id());
        assertEquals(second.sessions(), third.sessions());
    }

    @Test public void alreadyCoveredGoalDoesNotReceiveExtraTime() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(8), 60, 2);
        StudySession missed = missed(goal);
        StudySession existing = StudySession.planned(goal.id(), MONDAY.plusDays(4).atTime(18, 0), 60);
        RescueResult result = run(List.of(goal), List.of(missed, existing), windows(), missed.id());
        assertEquals(0, result.scheduledMinutes());
        assertEquals(0, result.totalRemainingMinutes());
        assertEquals(2, result.sessions().size());
    }

    @Test public void lowAvailabilityReportsUnplacedMinutesAndPreservesOtherPlans() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(8), 60, 2);
        WorkItem unrelated = WorkItem.create("MATH", "Practice", MONDAY.plusDays(8), 60, 2);
        StudySession missed = missed(goal);
        StudySession other = StudySession.planned(unrelated.id(), MONDAY.plusDays(3).atTime(18, 30), 30);
        EnumMap<DayOfWeek, Availability> w = windows();
        w.put(DayOfWeek.THURSDAY, new Availability(DayOfWeek.THURSDAY,
                LocalTime.of(17, 0), LocalTime.of(19, 0), true));
        w.put(DayOfWeek.FRIDAY, new Availability(DayOfWeek.FRIDAY,
                LocalTime.of(17, 0), LocalTime.of(20, 0), false));
        RescueResult result = run(List.of(goal, unrelated), List.of(missed, other), w, missed.id());
        assertEquals(30, result.scheduledMinutes());
        assertEquals(30, result.totalRemainingMinutes());
        assertTrue(result.sessions().contains(other));
    }

    @Test public void selectedRescueSurvivesSaveLoadWithoutDuplicating() throws Exception {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(8), 120, 2);
        StudySession missed = missed(goal);
        RescueResult initial = run(List.of(goal), List.of(missed), windows(), missed.id());
        PlannerState before = new PlannerState();
        before.work.add(goal);
        before.sessions.addAll(initial.sessions());
        before.availability.putAll(windows());
        Path folder = Files.createTempDirectory("rescue-selected");
        Path file = folder.resolve("save.tsv");
        try {
            LocalStorage.save(file, before);
            PlannerState loaded = LocalStorage.load(file);
            assertEquals(before.sessions, loaded.sessions);
            RescueResult again = run(loaded.work, loaded.sessions, windows(), missed.id());
            assertEquals(initial.sessions(), again.sessions());
        } finally { Files.deleteIfExists(file); Files.deleteIfExists(folder); }
    }

    @Test public void legacyV2SevenFieldSaveIsReadable() throws Exception {
        Path file = Files.createTempFile("old-version-rescue", ".tsv");
        try {
            WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(8), 120, 2);
            StudySession old = missed(goal);
            PlannerState state = new PlannerState();
            state.work.add(goal);
            state.sessions.add(old);
            LocalStorage.save(file, state);
            List<String> lines = Files.readAllLines(file);
            List<String> oldFormat = new ArrayList<>();
            for (String line : lines) {
                if (line.startsWith("SESSION\t")) {
                    int pos = line.lastIndexOf('\t');
                    line = line.substring(0, pos); // strip v3 source ID
                }
                oldFormat.add(line);
            }
            Files.write(file, oldFormat);
            PlannerState loaded = LocalStorage.load(file);
            assertEquals(state.sessions, loaded.sessions);
        } finally { Files.deleteIfExists(file); }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSelectedPlannedSession() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(8), 120, 2);
        StudySession planned = StudySession.planned(goal.id(), MONDAY.plusDays(3).atTime(17, 0), 30);
        run(List.of(goal), List.of(planned), windows(), planned.id());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSelectedMissedSessionFromLaterThanChosenWeek() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(14), 120, 2);
        StudySession futureMiss = StudySession.planned(goal.id(), MONDAY.plusDays(8).atTime(17, 0), 30)
                .withStatus(SessionStatus.SIMULATED_MISSED);
        run(List.of(goal), List.of(futureMiss), windows(), futureMiss.id());
    }

    @Test public void selectedRescueDoesNotScheduleOnExamDay() {
        WorkItem goal = WorkItem.create("ELEC", "Circuits", MONDAY.plusDays(4), 60, 2);
        StudySession missed = missed(goal);
        EnumMap<DayOfWeek, Availability> w = windows();
        w.put(DayOfWeek.THURSDAY, new Availability(DayOfWeek.THURSDAY,
                LocalTime.of(17, 0), LocalTime.of(18, 0), true));
        RescueResult result = run(List.of(goal), List.of(missed), w, missed.id());
        assertEquals(0, result.scheduledMinutes());
        assertEquals(60, result.totalRemainingMinutes());
    }
}
