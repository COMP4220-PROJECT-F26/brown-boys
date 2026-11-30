package ca.uwindsor.studyplanner.grade.model;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

public record GradeScenario(String id, String courseId, String name, double targetGrade,
                            LocalDateTime createdAt, Map<String, Double> predictions) {
    public GradeScenario {
        if (id == null || id.isBlank() || courseId == null || courseId.isBlank())
            throw new IllegalArgumentException("Scenario must belong to a course.");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Scenario name is required.");
        Assessment.validatePercent(targetGrade, "Target grade");
        if (createdAt == null || predictions == null) throw new IllegalArgumentException("Invalid scenario.");
        predictions.forEach((key, score) -> {
            if (key == null || key.isBlank() || score == null) throw new IllegalArgumentException("Invalid prediction.");
            Assessment.validatePercent(score, "Prediction");
        });
        name = name.trim();
        predictions = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(predictions));
    }
    @Override public String toString() { return name; }
}
