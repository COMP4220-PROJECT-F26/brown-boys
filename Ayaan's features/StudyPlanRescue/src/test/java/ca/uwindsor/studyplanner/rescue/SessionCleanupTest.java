package ca.uwindsor.studyplanner.rescue;

import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.SessionCleanup;
import ca.uwindsor.studyplanner.rescue.storage.LocalStorage;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.Assert.*;

public class SessionCleanupTest {
    private final LocalDateTime now = LocalDateTime.of(2026, 11, 26, 12, 0);
    private final WorkItem goal = WorkItem.create("COMP 4220", "JUnit", LocalDate.of(2026, 12, 7), 120, 3);
    private final StudySession demo = new StudySession("demo", goal.id(), now.plusDays(1), 60,
            SessionStatus.SIMULATED_MISSED, false);
    private final StudySession unfinishedDemoReplacement = new StudySession("linked", goal.id(), now.plusDays(1).plusHours(1),
            30, SessionStatus.PLANNED, true, demo.id());
    private final StudySession completedDemoReplacement = new StudySession("completedLinked", goal.id(), now.plusDays(1).plusHours(2),
            30, SessionStatus.COMPLETED, true, demo.id());
    private final StudySession otherCourse = new StudySession("unrelated", goal.id(), now.plusDays(2), 30,
            SessionStatus.PLANNED, false);
    private final StudySession stale = new StudySession("oldPlanned", goal.id(), now.minusDays(10), 30,
            SessionStatus.PLANNED, false);
    private List<StudySession> sessions() {
        return List.of(demo, unfinishedDemoReplacement, completedDemoReplacement, otherCourse, stale);
    }
    @Test public void simulatedScopeKeepsCompletedAndUnrelatedSessions() {
        Set<String> ids = SessionCleanup.preview(sessions(), SessionCleanup.Scope.SIMULATED, Set.of(), now);
        assertEquals(Set.of("demo", "linked"), ids);
    }
    @Test public void pastPlannedOnlyRemovesPastUnfinishedSessions() {
        Set<String> ids = SessionCleanup.preview(sessions(), SessionCleanup.Scope.PAST_PLANNED, Set.of(), now);
        assertEquals(Set.of("oldPlanned"), ids);
    }
    @Test public void visibleScopeRemovesOnlyVisibleRows() {
        Set<String> ids = SessionCleanup.preview(sessions(), SessionCleanup.Scope.VISIBLE, Set.of("linked", "unrelated"), now);
        assertEquals(Set.of("linked", "unrelated"), ids);
    }
    @Test public void allScopeIncludesCompletedAndMissedHistory() {
        assertEquals(5, SessionCleanup.preview(sessions(), SessionCleanup.Scope.ALL, Set.of(), now).size());
    }
    @Test public void removingIdsDoesNotModifyOriginalList() {
        List<StudySession> original = new ArrayList<>(sessions());
        List<StudySession> cleaned = SessionCleanup.afterRemoval(original, Set.of("demo", "linked"));
        assertEquals(5, original.size());
        assertEquals(3, cleaned.size());
        assertTrue(cleaned.contains(completedDemoReplacement));
        assertTrue(cleaned.contains(otherCourse));
    }
    @Test public void backupRoundTripPreservesExactOriginalStateBeforeCleanup() throws Exception {
        Path temp = Files.createTempDirectory("rescue-v4-cleanup-");
        try {
            PlannerState original = new PlannerState();
            original.work.add(goal);
            original.sessions.addAll(sessions());
            Path backup = temp.resolve("backups").resolve("before-cleanup.tsv");
            Path live = temp.resolve("live.tsv");
            LocalStorage.save(backup, original);
            PlannerState changed = new PlannerState();
            changed.work.addAll(original.work);
            changed.availability.putAll(original.availability);
            changed.sessions.addAll(SessionCleanup.afterRemoval(original.sessions, Set.of("demo", "linked")));
            LocalStorage.save(live, changed);
            assertEquals(5, LocalStorage.load(backup).sessions.size());
            assertEquals(3, LocalStorage.load(live).sessions.size());
            assertEquals(original.sessions, LocalStorage.load(backup).sessions);
            assertEquals(original.work, LocalStorage.load(live).work);
        } finally {
            try (var walk = Files.walk(temp)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (Exception ignored) {}
                });
            }
        }
    }
}
