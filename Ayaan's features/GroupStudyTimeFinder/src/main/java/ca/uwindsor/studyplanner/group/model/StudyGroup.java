package ca.uwindsor.studyplanner.group.model;
import java.util.List;
public record StudyGroup(String id, String name, String course, List<String> memberIds) {
    public StudyGroup {
        if (id == null || id.isBlank() || name == null || name.isBlank() || course == null || course.isBlank())
            throw new IllegalArgumentException("Enter a group name and course.");
        name = name.trim(); course = course.trim();
        memberIds = List.copyOf(memberIds);
    }
    public StudyGroup withMembers(List<String> ids) { return new StudyGroup(id,name,course,ids); }
    @Override public String toString() { return name + " (" + course + ")"; }
}
