package ca.uwindsor.studyplanner.group.model;
public record Member(String id, String name) {
    public Member {
        if (id == null || id.isBlank() || name == null || name.isBlank())
            throw new IllegalArgumentException("Member name is required.");
        name = name.trim();
    }
    @Override public String toString() { return name; }
}
