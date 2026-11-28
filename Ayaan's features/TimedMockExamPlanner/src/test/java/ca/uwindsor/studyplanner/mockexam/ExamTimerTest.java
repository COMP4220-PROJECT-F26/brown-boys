package ca.uwindsor.studyplanner.mockexam;

import ca.uwindsor.studyplanner.mockexam.model.*;
import ca.uwindsor.studyplanner.mockexam.service.*;
import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;

public class ExamTimerTest {
    private static final Instant NOW = Instant.parse("2026-11-26T12:00:00Z");
    private MockExam exam() { return new MockExam("e", "ELEC 2141", "Circuits", LocalDateTime.of(2026,12,2,17,0), 2, 5, 70); }

    @Test public void runningCountsRealElapsedSeconds() {
        ExamAttempt a = new ExamAttempt("a", "e", AttemptStatus.RUNNING, NOW, NOW, 0, 0, null, null);
        assertEquals(90, ExamTimer.remainingSeconds(exam(), a, NOW.plusSeconds(30)));
    }
    @Test public void pauseDoesNotCountClockTime() {
        ExamAttempt a = new ExamAttempt("a", "e", AttemptStatus.PAUSED, NOW, null, 33, 2, null, null);
        assertEquals(87, ExamTimer.remainingSeconds(exam(), a, NOW.plusSeconds(5 * 3600)));
    }
    @Test public void countdownStopsAtZero() {
        ExamAttempt a = new ExamAttempt("a", "e", AttemptStatus.RUNNING, NOW, NOW, 0, 0, null, null);
        assertEquals(0, ExamTimer.remainingSeconds(exam(), a, NOW.plusSeconds(999)));
    }
    @Test public void clockBeforeStartCannotProduceNegativeElapsed() {
        ExamAttempt a = new ExamAttempt("a", "e", AttemptStatus.RUNNING, NOW, NOW, 0, 0, null, null);
        assertEquals(120, ExamTimer.remainingSeconds(exam(), a, NOW.minusSeconds(20)));
    }
    @Test public void formatAndScoreWork() {
        assertEquals("01:02:03", ExamTimer.format(3723));
        assertEquals(80, ExamTimer.scorePercent(4, 5));
        assertEquals(67, ExamTimer.scorePercent(2, 3));
    }
    @Test(expected=IllegalArgumentException.class) public void invalidScoreRejected() {
        ExamTimer.scorePercent(6, 5);
    }
}
