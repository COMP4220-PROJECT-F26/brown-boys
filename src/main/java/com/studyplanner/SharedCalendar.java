package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.*;
import java.time.*;
import java.util.*;

/**
 * Confirmed commitments shared by the individual planners. Suggested assignments are not bookings.
 */
public final class SharedCalendar {
  public record Entry(
      String id, String title, String kind, LocalDateTime start, LocalDateTime end) {}

  private SharedCalendar() {}

  static boolean table(Connection c, String name) throws SQLException {
    try (var q = c.prepareStatement("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?")) {
      q.setString(1, name);
      try (var r = q.executeQuery()) {
        return r.next();
      }
    }
  }

  static JsonNode saved(Connection c, String table) throws SQLException {
    if (!table(c, table)) return AssignmentReview.JSON.createObjectNode();
    try (var q = c.createStatement();
        var r = q.executeQuery("SELECT json FROM " + table + " WHERE id=1")) {
      try {
        return r.next()
            ? SuiteJson.JSON.readTree(r.getString(1))
            : AssignmentReview.JSON.createObjectNode();
      } catch (Exception e) {
        throw new SQLException("Saved calendar details could not be read.", e);
      }
    }
  }

  public static List<Entry> entries(
      String url, LocalDate from, LocalDate to, Clock clock, boolean includeExamStudy)
      throws SQLException {
    var out = new ArrayList<Entry>();
    try (var c = Database.open(url)) {
      var schedule = saved(c, "course_schedule_state");
      var selected = new HashSet<String>();
      schedule.path("selected").forEach(n -> selected.add(n.asText()));
      if (!selected.isEmpty()) {
        LocalDate first = LocalDate.parse(schedule.path("startDate").asText()),
            last = LocalDate.parse(schedule.path("endDate").asText());
        if (first.isBefore(from)) first = from;
        if (last.isAfter(to)) last = to;
        for (var course : schedule.path("courses"))
          for (var option : course.path("options"))
            if (selected.contains(option.path("id").asText()))
              for (var meeting : option.path("meetings"))
                for (var date = first; !date.isAfter(last); date = date.plusDays(1))
                  if (date.getDayOfWeek().getValue() == meeting.path("day").asInt())
                    out.add(
                        new Entry(
                            "class:"
                                + option.path("id").asText()
                                + ":"
                                + date
                                + ":"
                                + meeting.path("start").asText(),
                            course.path("code").asText() + " · " + option.path("name").asText(),
                            "Class",
                            date.atTime(LocalTime.parse(meeting.path("start").asText())),
                            date.atTime(LocalTime.parse(meeting.path("end").asText()))));
      }
      var suite = saved(c, "suite_state");
      String me = suite.path("meId").asText();
      if (!me.isBlank())
        for (var meeting : suite.path("group").path("sessions"))
          if (meeting.path("status").asText().equals("PLANNED")) {
            boolean attendee = false;
            for (var m : meeting.path("memberIds")) attendee |= m.asText().equals(me);
            if (attendee) {
              var start =
                  LocalDate.parse(meeting.path("date").asText())
                      .atTime(LocalTime.parse(meeting.path("start").asText()));
              out.add(
                  new Entry(
                      "group:" + meeting.path("id").asText(),
                      meeting.path("topic").asText(),
                      "Group study",
                      start,
                      start.plusMinutes(meeting.path("minutes").asInt())));
            }
          }
      var defs = new HashMap<String, JsonNode>();
      for (var mock : suite.path("mock").path("exams")) {
        defs.put(mock.path("id").asText(), mock);
        if (mock.path("hasScheduledTime").asBoolean()) {
          var start = LocalDateTime.parse(mock.path("scheduledFor").asText());
          out.add(
              new Entry(
                  "mock:" + mock.path("id").asText(),
                  mock.path("title").asText(),
                  "Mock exam",
                  start,
                  start.plusMinutes(mock.path("durationMinutes").asInt())));
        }
      }
      for (var a : suite.path("mock").path("attempts"))
        if (a.path("status").asText().equals("RUNNING")
            && defs.containsKey(a.path("examId").asText())) {
          var def = defs.get(a.path("examId").asText());
          var start = Instant.parse(a.path("runningSince").asText());
          long seconds =
              def.path("durationMinutes").asLong() * 60 - a.path("savedElapsedSeconds").asLong();
          out.add(
              new Entry(
                  "active-mock:" + a.path("examId").asText(),
                  def.path("title").asText(),
                  "Running mock",
                  LocalDateTime.ofInstant(start, clock.getZone()),
                  LocalDateTime.ofInstant(
                      start.plusSeconds(Math.max(0, seconds)), clock.getZone())));
        }
      if (includeExamStudy && table(c, "study_plan_sessions"))
        try (var q = c.createStatement();
            var r =
                q.executeQuery(
                    "SELECT id,exam_name,topic_name,starts_at,minutes,status FROM"
                        + " study_plan_sessions WHERE status IN ('PLANNED','COMPLETED')")) {
          while (r.next()) {
            var start = LocalDateTime.parse(r.getString(4));
            out.add(
                new Entry(
                    "study:" + r.getLong(1),
                    r.getString(2) + " · " + r.getString(3),
                    "Exam study",
                    start,
                    start.plusMinutes(r.getInt(5))));
          }
        }
    }
    return out.stream()
        .filter(e ->
            e.end().isAfter(from.atStartOfDay())
                && e.start().isBefore(to.plusDays(1).atStartOfDay()))
        .sorted(Comparator.comparing(Entry::start).thenComparing(Entry::id))
        .toList();
  }

  /** Availability is stored in whole minutes; round occupied time outward, never into a booking. */
  public static WorkloadPlanner.Busy busy(Entry entry) {
    var start = entry.start().withSecond(0).withNano(0);
    var end = entry.end().withSecond(0).withNano(0);
    if (end.isBefore(entry.end())) end = end.plusMinutes(1);
    return new WorkloadPlanner.Busy(start, end, entry.title());
  }

  public static List<AvailabilitySlot> free(String url, List<AvailabilitySlot> slots, Clock clock)
      throws SQLException {
    if (slots.isEmpty()) return List.of();
    var first = slots.stream().map(AvailabilitySlot::date).min(LocalDate::compareTo).orElseThrow();
    var last = slots.stream().map(AvailabilitySlot::date).max(LocalDate::compareTo).orElseThrow();
    var busy = entries(url, first, last, clock, false).stream().map(SharedCalendar::busy).toList();
    var out = new ArrayList<AvailabilitySlot>();
    for (var s : slots)
      for (var gap :
          WorkloadPlanner.subtract(
              new WorkloadPlanner.Busy(
                  s.date().atTime(s.start()), s.date().atTime(s.end()), "Study"),
              busy))
        out.add(new AvailabilitySlot(s.date(), gap.start().toLocalTime(), gap.end().toLocalTime()));
    return List.copyOf(out);
  }

  public static boolean overlaps(Entry a, Entry b) {
    return a.start.isBefore(b.end) && b.start.isBefore(a.end);
  }

  public static void dirty(Connection c) throws SQLException {
    if (table(c, "study_plan_state"))
      try (var q = c.createStatement()) {
        q.executeUpdate("UPDATE study_plan_state SET dirty=1 WHERE singleton=1");
      }
  }
}
