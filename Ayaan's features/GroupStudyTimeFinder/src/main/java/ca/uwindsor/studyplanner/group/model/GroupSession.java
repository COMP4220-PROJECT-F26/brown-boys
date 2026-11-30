package ca.uwindsor.studyplanner.group.model;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
public record GroupSession(String id, String groupId, String topic, LocalDate date,
                           LocalTime start, int minutes, List<String> memberIds, SessionStatus status) {
    public GroupSession {
        if (id == null || id.isBlank() || groupId == null || groupId.isBlank() ||
            topic == null || topic.isBlank() || date == null || start == null || status == null ||
            minutes < 15 || minutes > 480 || start.plusMinutes(minutes).toSecondOfDay() <= start.toSecondOfDay())
            throw new IllegalArgumentException("Enter a valid topic, time, and duration (15–480 min). Sessions must end that day.");
        topic = topic.trim(); memberIds = List.copyOf(memberIds);
    }
    public LocalTime end() { return start.plusMinutes(minutes); }
    public GroupSession withStatus(SessionStatus updated) { return new GroupSession(id,groupId,topic,date,start,minutes,memberIds,updated); }
}
