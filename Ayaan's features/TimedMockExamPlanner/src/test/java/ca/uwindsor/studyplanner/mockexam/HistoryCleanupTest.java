package ca.uwindsor.studyplanner.mockexam;

import ca.uwindsor.studyplanner.mockexam.model.*;
import ca.uwindsor.studyplanner.mockexam.service.MockExamService;
import ca.uwindsor.studyplanner.mockexam.storage.LocalStorage;
import java.nio.file.*;
import java.time.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class HistoryCleanupTest {
    private static final Instant BASE = Instant.parse("2026-11-20T12:00:00Z");

    @Test public void deleteOnlySelectedAttemptAndKeepExam() throws Exception {
        Path file = Files.createTempDirectory("history-single").resolve("planner-data.tsv");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam exam = s.addExam("ELEC 2141", "Circuits", LocalDateTime.of(2026, 12, 2, 17, 0), 5, 10, 70);
        ExamAttempt first = s.start(exam.id(), BASE);
        s.finish(first.id(), BASE.plusSeconds(12));
        s.recordScore(first.id(), 5, 4);
        ExamAttempt second = s.start(exam.id(), BASE.plusSeconds(20));
        s.finish(second.id(), BASE.plusSeconds(31));
        assertEquals(1, s.deleteFinishedAttempt(first.id()));
        assertEquals(1, s.snapshot().attempts().size());
        assertEquals(second.id(), s.snapshot().attempts().get(0).id());
        assertEquals(1, s.snapshot().exams().size());
        assertEquals(1, new MockExamService(new LocalStorage(file)).snapshot().attempts().size());
        try (var files = Files.list(file.getParent().resolve("backups"))) {
            assertEquals(1, files.count());
        }
    }

    @Test public void clearUnscoredKeepsScoredAndActiveAttempts() throws Exception {
        Path file = Files.createTempDirectory("history-unscored").resolve("planner-data.tsv");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam exam = s.addExam("Math", "Integration", LocalDateTime.of(2026, 12, 2, 17, 0), 5, 10, 70);
        ExamAttempt scored = s.start(exam.id(), BASE); s.finish(scored.id(), BASE.plusSeconds(1));
        s.recordScore(scored.id(), 2, 1);
        ExamAttempt unscored = s.start(exam.id(), BASE.plusSeconds(2)); s.finish(unscored.id(), BASE.plusSeconds(3));
        ExamAttempt active = s.start(exam.id(), BASE.plusSeconds(4));
        assertEquals(1, s.clearUnscoredHistory());
        assertEquals(2, s.snapshot().attempts().size());
        assertTrue(s.snapshot().attempts().stream().anyMatch(a -> a.id().equals(scored.id())));
        assertTrue(s.snapshot().attempts().stream().anyMatch(a -> a.id().equals(active.id())));
        assertEquals(0, s.clearUnscoredHistory());
        assertEquals(2, new MockExamService(new LocalStorage(file)).snapshot().attempts().size());
    }

    @Test public void clearHistoryKeepsExamsAndPausedTimer() throws Exception {
        Path file = Files.createTempDirectory("history-all").resolve("planner-data.tsv");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam exam = s.addExam("COMP 4220", "Agile", LocalDateTime.of(2026, 12, 2, 17, 0), 5, 10, 70);
        ExamAttempt old = s.start(exam.id(), BASE); s.finish(old.id(), BASE.plusSeconds(7));
        ExamAttempt paused = s.start(exam.id(), BASE.plusSeconds(10)); s.pause(paused.id(), BASE.plusSeconds(15));
        assertEquals(1, s.clearFinishedHistory());
        assertEquals(1, s.snapshot().attempts().size());
        assertEquals(paused.id(), s.snapshot().attempts().get(0).id());
        assertEquals(AttemptStatus.PAUSED, s.snapshot().attempts().get(0).status());
        assertEquals(1, s.snapshot().exams().size());
        assertEquals(1, new MockExamService(new LocalStorage(file)).snapshot().attempts().size());
    }

    @Test public void cannotDeleteRunningOrPausedAttempt() throws Exception {
        Path file = Files.createTempDirectory("history-active").resolve("planner-data.tsv");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam exam = s.addExam("Math", "Algebra", LocalDateTime.now(), 3, 8, 70);
        ExamAttempt active = s.start(exam.id(), BASE);
        try { s.deleteFinishedAttempt(active.id()); fail("Running attempt was deleted"); }
        catch (IllegalStateException expected) { }
        s.pause(active.id(), BASE.plusSeconds(3));
        try { s.deleteFinishedAttempt(active.id()); fail("Paused attempt was deleted"); }
        catch (IllegalStateException expected) { }
        assertEquals(1, s.snapshot().attempts().size());
        assertFalse(Files.exists(file.getParent().resolve("backups")));
    }

    @Test public void backupContainsFullPlanBeforeCleanup() throws Exception {
        Path file = Files.createTempDirectory("history-backup").resolve("planner-data.tsv");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam exam = s.addExam("Physics", "Waves", LocalDateTime.now(), 3, 10, 70);
        ExamAttempt old = s.start(exam.id(), BASE); s.finish(old.id(), BASE.plusSeconds(2));
        s.clearFinishedHistory();
        Path backup;
        try (var files = Files.list(file.getParent().resolve("backups"))) {
            backup = files.findFirst().orElseThrow();
        }
        PlannerData before = new LocalStorage(backup).load();
        assertEquals(1, before.exams().size());
        assertEquals(1, before.attempts().size());
        assertTrue(new LocalStorage(file).load().attempts().isEmpty());
    }
}
