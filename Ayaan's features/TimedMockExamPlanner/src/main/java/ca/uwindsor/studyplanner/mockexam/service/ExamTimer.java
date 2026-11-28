package ca.uwindsor.studyplanner.mockexam.service;

import ca.uwindsor.studyplanner.mockexam.model.*;
import java.time.Duration;
import java.time.Instant;

/** Calculates countdown values from real timestamps, not UI timer callbacks. */
public final class ExamTimer {
    private ExamTimer() { }

    public static long elapsedSeconds(MockExam exam, ExamAttempt attempt, Instant now) {
        long elapsed = attempt.savedElapsedSeconds();
        if (attempt.status() == AttemptStatus.RUNNING) {
            elapsed += Math.max(0, Duration.between(attempt.runningSince(), now).getSeconds());
        }
        return Math.max(0, Math.min(elapsed, exam.durationMinutes() * 60L));
    }

    public static long remainingSeconds(MockExam exam, ExamAttempt attempt, Instant now) {
        return Math.max(0, exam.durationMinutes() * 60L - elapsedSeconds(exam, attempt, now));
    }

    public static String format(long seconds) {
        long hours = seconds / 3600;
        return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", hours,
                (seconds % 3600) / 60, seconds % 60);
    }

    public static int scorePercent(int correct, int questions) {
        if (questions <= 0 || correct < 0 || correct > questions) {
            throw new IllegalArgumentException("Invalid question or answer count.");
        }
        return (int) Math.round(correct * 100.0 / questions);
    }
}
