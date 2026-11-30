package ca.uwindsor.studyplanner.grade.model;

public record Course(String id, String name) {
    public Course {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Course ID is required.");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Course name is required.");
        name = name.trim();
    }
    @Override public String toString() { return name; }
}
