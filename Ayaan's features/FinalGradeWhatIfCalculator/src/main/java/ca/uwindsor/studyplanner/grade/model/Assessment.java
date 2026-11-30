package ca.uwindsor.studyplanner.grade.model;

public record Assessment(String id, String courseId, String name, String category, double weight, Double actualGrade) {
    public Assessment {
        if (id == null || id.isBlank() || courseId == null || courseId.isBlank())
            throw new IllegalArgumentException("An assessment must belong to a course.");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Assessment name is required.");
        if (category == null || category.isBlank()) throw new IllegalArgumentException("Assessment category is required.");
        validatePercent(weight, "Weight");
        if (actualGrade != null) validatePercent(actualGrade, "Actual grade");
        name = name.trim(); category = category.trim();
    }
    public static void validatePercent(double value, String field) {
        if (!Double.isFinite(value) || value < 0 || value > 100)
            throw new IllegalArgumentException(field + " must be between 0 and 100.");
    }
    public boolean graded() { return actualGrade != null; }
}
