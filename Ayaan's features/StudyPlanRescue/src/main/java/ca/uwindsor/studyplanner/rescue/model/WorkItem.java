package ca.uwindsor.studyplanner.rescue.model;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** A study goal, separate from the sessions used to complete it. */
public record WorkItem(String id, String course, String topic, LocalDate examDate,
                       int targetMinutes, int confidence) {
    public WorkItem {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(topic, "topic");
        Objects.requireNonNull(examDate, "examDate");
        if (id.isBlank() || course.isBlank() || topic.isBlank()) {
            throw new IllegalArgumentException("ID, course and topic cannot be empty.");
        }
        if (targetMinutes < 0 || targetMinutes > 100_000) {
            throw new IllegalArgumentException("Study target must be between 0 and 100000 minutes.");
        }
        if (confidence < 1 || confidence > 5) {
            throw new IllegalArgumentException("Confidence must be between 1 and 5.");
        }
    }

    public static WorkItem create(String course, String topic, LocalDate examDate,
                                  int targetMinutes, int confidence) {
        return new WorkItem(UUID.randomUUID().toString(), course.trim(), topic.trim(),
                            examDate, targetMinutes, confidence);
    }
}
