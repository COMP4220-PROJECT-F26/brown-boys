package ca.uwindsor.studyplanner.mockexam;

import ca.uwindsor.studyplanner.mockexam.model.*;
import ca.uwindsor.studyplanner.mockexam.service.*;
import ca.uwindsor.studyplanner.mockexam.storage.LocalStorage;
import org.junit.Test;
import java.nio.file.*;
import java.time.*;
import static org.junit.Assert.*;

public class MockExamServiceTest {
    static final Instant T = Instant.parse("2026-11-26T13:00:00Z");
    private MockExamService service() throws Exception {
        return new MockExamService(new LocalStorage(Files.createTempDirectory("mockexam-tests").resolve("data.tsv")));
    }
    private MockExam add(MockExamService s) throws Exception {
        return s.addExam("COMP 4220", "Agile practice", LocalDateTime.of(2026,12,5,10,0), 2, 5, 75);
    }

    @Test public void pauseResumeAndFinishKeepElapsedAccurate() throws Exception {
        MockExamService s = service(); MockExam e = add(s);
        ExamAttempt a = s.start(e.id(), T);
        s.updateAnswered(a.id(), 2, T.plusSeconds(20));
        s.pause(a.id(), T.plusSeconds(30));
        assertEquals(30, s.getAttempt(a.id()).savedElapsedSeconds());
        s.resume(a.id(), T.plusSeconds(20 * 60));
        s.finish(a.id(), T.plusSeconds(20 * 60).plusSeconds(40));
        ExamAttempt done = s.getAttempt(a.id());
        assertEquals(AttemptStatus.FINISHED, done.status());
        assertEquals(70, done.savedElapsedSeconds());
        assertEquals(2, done.answered());
    }
    @Test public void timeUpOccursAtDeadline() throws Exception {
        MockExamService s = service(); MockExam e = add(s);
        ExamAttempt a = s.start(e.id(), T);
        assertTrue(s.synchronize(T.plusSeconds(150)));
        ExamAttempt over = s.getAttempt(a.id());
        assertEquals(AttemptStatus.TIME_UP, over.status());
        assertEquals(120, over.savedElapsedSeconds());
        assertEquals(T.plusSeconds(120), over.finishedAt());
    }
    @Test public void pausedExamDoesNotExpireWhileClosed() throws Exception {
        MockExamService s = service(); MockExam e = add(s);
        ExamAttempt a = s.start(e.id(), T);
        s.pause(a.id(), T.plusSeconds(40));
        assertFalse(s.synchronize(T.plusSeconds(3 * 86400)));
        assertEquals(AttemptStatus.PAUSED, s.getAttempt(a.id()).status());
    }
    @Test public void cannotStartTwoAttemptsSimultaneously() throws Exception {
        MockExamService s = service(); MockExam e = add(s); s.start(e.id(), T);
        try { s.start(e.id(), T.plusSeconds(1)); fail("Should reject second active attempt"); }
        catch (IllegalStateException expected) { }
    }
    @Test public void canRetryFinishedExam() throws Exception {
        MockExamService s = service(); MockExam e = add(s); ExamAttempt a = s.start(e.id(), T);
        s.finish(a.id(), T.plusSeconds(12));
        assertNotEquals(a.id(), s.start(e.id(), T.plusSeconds(20)).id());
    }
    @Test public void scoreValidationAndTarget() throws Exception {
        MockExamService s = service(); MockExam e = add(s); ExamAttempt a = s.start(e.id(), T);
        s.finish(a.id(), T.plusSeconds(20));
        try { s.recordScore(a.id(), 3, 4); fail("Invalid correct count accepted"); }
        catch (IllegalArgumentException expected) { }
        s.recordScore(a.id(), 5, 4);
        assertEquals(Integer.valueOf(4), s.getAttempt(a.id()).correct());
        assertEquals(80, ExamTimer.scorePercent(s.getAttempt(a.id()).correct(), e.questionCount()));
    }
    @Test public void cannotRecordScoreWhileRunning() throws Exception {
        MockExamService s = service(); MockExam e = add(s); ExamAttempt a = s.start(e.id(), T);
        try { s.recordScore(a.id(), 1, 1); fail("Allowed score on active exam"); }
        catch (IllegalStateException expected) { }
    }
    @Test public void updatesAnsweredWithBounds() throws Exception {
        MockExamService s = service(); MockExam e = add(s); ExamAttempt a = s.start(e.id(), T);
        try { s.updateAnswered(a.id(), 6, T); fail("Answered count exceeded total"); }
        catch (IllegalArgumentException expected) { }
        s.updateAnswered(a.id(), 5, T);
        assertEquals(5, s.getAttempt(a.id()).answered());
    }
    @Test public void editCannotChangeExamStructureAfterAttempt() throws Exception {
        MockExamService s = service(); MockExam e = add(s); ExamAttempt a = s.start(e.id(), T);
        s.finish(a.id(), T.plusSeconds(10));
        try { s.updateExam(new MockExam(e.id(), e.course(), e.title(), e.scheduledFor(), 4, 5, 70)); fail(); }
        catch (IllegalArgumentException expected) { }
    }
    @Test public void deleteAlsoRemovesAttempts() throws Exception {
        MockExamService s = service(); MockExam e = add(s); ExamAttempt a = s.start(e.id(), T);
        s.finish(a.id(), T.plusSeconds(12));
        s.deleteExam(e.id());
        assertTrue(s.snapshot().exams().isEmpty());
        assertTrue(s.snapshot().attempts().isEmpty());
    }
}
