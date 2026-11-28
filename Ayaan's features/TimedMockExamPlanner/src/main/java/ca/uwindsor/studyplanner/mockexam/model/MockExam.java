package ca.uwindsor.studyplanner.mockexam.model;

import java.time.LocalDateTime;
import java.util.Objects;

/** A reusable practice exam definition, not a single attempt. */
public record MockExam(String id, String course, String title, LocalDateTime scheduledFor,
                       int durationMinutes, int questionCount, int targetPercent, boolean hasScheduledTime) {
    public MockExam {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(scheduledFor, "scheduledFor");
        if (id.isBlank() || course.isBlank() || title.isBlank()) {
            throw new IllegalArgumentException("Course and exam title are required.");
        }
        if (course.length() > 80 || title.length() > 120) {
            throw new IllegalArgumentException("Course or title is too long.");
        }
        if (durationMinutes < 1 || durationMinutes > 720) {
            throw new IllegalArgumentException("Duration must be between 1 and 720 minutes.");
        }
        if (questionCount < 1 || questionCount > 1000) {
            throw new IllegalArgumentException("Question count must be between 1 and 1000.");
        }
        if (targetPercent < 0 || targetPercent > 100) {
            throw new IllegalArgumentException("Target score must be between 0 and 100%.");
        }
    }

    // Keep the original constructor for other parts of the project and existing tests.
    public MockExam(String id, String course, String title, LocalDateTime scheduledFor,
                    int durationMinutes, int questionCount, int targetPercent) {
        this(id, course, title, scheduledFor, durationMinutes, questionCount, targetPercent, true);
    }

    @Override public String toString() {
        return course + " — " + title;
    }
}
