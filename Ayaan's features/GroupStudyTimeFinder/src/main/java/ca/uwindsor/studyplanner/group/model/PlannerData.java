package ca.uwindsor.studyplanner.group.model;
import java.util.List;
public record PlannerData(List<StudyGroup> groups, List<Member> members,
                          List<AvailabilitySlot> availability, List<GroupSession> sessions) {
    public PlannerData {
        groups = List.copyOf(groups);
        members = List.copyOf(members);
        availability = List.copyOf(availability);
        sessions = List.copyOf(sessions);
    }
    public static PlannerData empty() { return new PlannerData(List.of(), List.of(), List.of(), List.of()); }
}
