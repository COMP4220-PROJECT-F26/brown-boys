package ca.uwindsor.studyplanner.mockexam.model;

import java.time.Instant;
import java.util.Objects;

/** One timed attempt. Elapsed seconds do not include time spent paused. */
public record ExamAttempt(String id, String examId, AttemptStatus status, Instant startedAt,
                          Instant runningSince, long savedElapsedSeconds, int answered,
                          Integer correct, Instant finishedAt) {
    public ExamAttempt {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(examId, "examId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(startedAt, "startedAt");
        if (id.isBlank() || examId.isBlank() || savedElapsedSeconds < 0 || answered < 0) {
            throw new IllegalArgumentException("Invalid attempt data.");
        }
        if (status == AttemptStatus.RUNNING && runningSince == null) {
            throw new IllegalArgumentException("A running attempt requires a start timestamp.");
        }
        if (status != AttemptStatus.RUNNING && runningSince != null) {
            throw new IllegalArgumentException("Only running attempts can have a running timestamp.");
        }
        if (status.isActive() && finishedAt != null) {
            throw new IllegalArgumentException("An active attempt cannot have a finish timestamp.");
        }
        if (!status.isActive() && finishedAt == null) {
            throw new IllegalArgumentException("Finished attempts require a finish timestamp.");
        }
        if (correct != null && (correct < 0 || correct > answered)) {
            throw new IllegalArgumentException("Correct answers must be between 0 and answered questions.");
        }
    }

    public boolean hasScore() { return correct != null; }
}
