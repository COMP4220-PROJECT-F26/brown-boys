package ca.uwindsor.studyplanner.mockexam;

import ca.uwindsor.studyplanner.mockexam.model.*;
import ca.uwindsor.studyplanner.mockexam.service.*;
import ca.uwindsor.studyplanner.mockexam.storage.LocalStorage;
import org.junit.Test;
import java.nio.file.*;
import java.time.*;
import java.util.List;
import static org.junit.Assert.*;

public class LocalStorageTest {
    static final Instant T = Instant.parse("2026-11-26T14:00:00Z");
    @Test public void saveReloadRetainsExamAndScoreWithSpecialCharacters() throws Exception {
        LocalStorage store = new LocalStorage(Files.createTempDirectory("mock-save").resolve("planner-data.tsv"));
        MockExamService s = new MockExamService(store);
        MockExam exam = s.addExam("COMP 4220", "Unit 1\tpractice & review", LocalDateTime.of(2026,12,4,10,0), 3, 12, 75);
        ExamAttempt a = s.start(exam.id(), T);
        s.updateAnswered(a.id(), 10, T.plusSeconds(4));
        s.finish(a.id(), T.plusSeconds(61));
        s.recordScore(a.id(), 10, 9);
        MockExamService reopened = new MockExamService(store);
        assertEquals(exam, reopened.getExam(exam.id()));
        assertEquals(s.getAttempt(a.id()), reopened.getAttempt(a.id()));
    }
    @Test public void runningExamContinuesAfterReloadAndCanExpire() throws Exception {
        LocalStorage store = new LocalStorage(Files.createTempDirectory("mock-running").resolve("planner-data.tsv"));
        MockExamService s = new MockExamService(store);
        MockExam exam = s.addExam("Math", "Integration", LocalDateTime.now(), 1, 10, 70);
        ExamAttempt a = s.start(exam.id(), T);
        MockExamService reopened = new MockExamService(store);
        assertTrue(reopened.synchronize(T.plusSeconds(75)));
        assertEquals(AttemptStatus.TIME_UP, reopened.getAttempt(a.id()).status());
    }
    @Test public void pausedExamStaysPausedAcrossReload() throws Exception {
        LocalStorage store = new LocalStorage(Files.createTempDirectory("mock-paused").resolve("planner-data.tsv"));
        MockExamService s = new MockExamService(store);
        MockExam exam = s.addExam("Math", "Integral", LocalDateTime.now(), 2, 5, 70);
        ExamAttempt a = s.start(exam.id(), T);
        s.pause(a.id(), T.plusSeconds(20));
        MockExamService reopened = new MockExamService(store);
        assertEquals(100, ExamTimer.remainingSeconds(exam, reopened.getAttempt(a.id()), T.plusSeconds(5 * 3600)));
    }
    @Test public void invalidSaveIsNotOverwrittenOnLoad() throws Exception {
        Path file = Files.createTempFile("mock-corrupt", ".tsv");
        Files.writeString(file, "unknown format");
        try { new MockExamService(new LocalStorage(file)); fail("Invalid file read"); }
        catch (java.io.IOException expected) { }
        assertEquals("unknown format", Files.readString(file));
    }
    @Test public void deletingExamCreatesBackup() throws Exception {
        Path file = Files.createTempDirectory("mock-backup").resolve("planner-data.tsv");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam e = s.addExam("ELEC", "RC", LocalDateTime.now(), 2, 5, 75);
        s.deleteExam(e.id());
        try (var stream = Files.list(file.getParent().resolve("backups"))) {
            assertEquals(1, stream.count());
        }
    }
}
