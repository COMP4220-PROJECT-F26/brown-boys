package ca.uwindsor.studyplanner.mockexam.model;

import java.util.List;
import java.util.Objects;

/** Snapshot used for local persistence and integration with other modules. */
public record PlannerData(List<MockExam> exams, List<ExamAttempt> attempts) {
    public PlannerData {
        Objects.requireNonNull(exams, "exams");
        Objects.requireNonNull(attempts, "attempts");
        exams = List.copyOf(exams);
        attempts = List.copyOf(attempts);
    }
}
