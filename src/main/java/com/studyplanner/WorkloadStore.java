package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import java.nio.file.Path;
import java.sql.*;
import java.time.*;
import java.util.*;

public final class WorkloadStore {
  private final String url;
  private final Clock clock;

  public WorkloadStore(Path file, Clock clock) throws SQLException {
    url = "jdbc:sqlite:" + file.toAbsolutePath();
    this.clock = clock;
    try (var c = Database.open(url);
        var s = c.createStatement()) {
      s.execute(
          "CREATE TABLE IF NOT EXISTS workload_state(id INTEGER PRIMARY KEY CHECK(id=1),revision"
              + " INTEGER NOT NULL,json TEXT NOT NULL)");
    }
  }

  public ObjectNode load() throws Exception {
    try (var c = Database.open(url);
        var s = c.createStatement();
        var r = s.executeQuery("SELECT revision,json FROM workload_state WHERE id=1")) {
      if (r.next()) {
        var data = (ObjectNode) AssignmentReview.JSON.readTree(r.getString(2));
        data.put("revision", r.getLong(1));
        return data;
      }
    }
    return (ObjectNode)
        AssignmentReview.JSON.readTree(
            "{\"revision\":0,\"assignments\":[],\"logs\":[],\"routine\":{\"days\":[1,2,3,4,5],\"start\":\"18:00\",\"end\":\"21:00\",\"minutes\":120,\"blockMinutes\":45},\"exceptions\":[]}");
  }

  private static boolean table(Connection c, String name) throws SQLException {
    try (var s = c.prepareStatement("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?")) {
      s.setString(1, name);
      try (var r = s.executeQuery()) {
        return r.next();
      }
    }
  }

  public ObjectNode response() throws Exception {
    var state = load();
    var busy = new ArrayList<WorkloadPlanner.Busy>();
    var limits = new HashMap<LocalDate, Integer>();
    var examMinutes = new HashMap<LocalDate, Integer>();
    var warnings = new ArrayList<String>();
    try (var c = Database.open(url)) {
      if (table(c, "study_plan_sessions"))
        try (var s = c.createStatement();
            var r =
                s.executeQuery(
                    "SELECT starts_at,minutes,status FROM study_plan_sessions WHERE status IN"
                        + " ('PLANNED','COMPLETED')")) {
          while (r.next()) {
            var start = LocalDateTime.parse(r.getString(1));
            int minutes = r.getInt(2);
            busy.add(new WorkloadPlanner.Busy(start, start.plusMinutes(minutes), "Exam study"));
            examMinutes.merge(start.toLocalDate(), minutes, Integer::sum);
          }
        }
      if (table(c, "study_plan_state"))
        try (var s = c.createStatement();
            var r = s.executeQuery("SELECT dirty FROM study_plan_state WHERE singleton=1")) {
          if (r.next() && r.getBoolean(1))
            warnings.add(
                "Your saved exam plan is marked out of date. Its existing sessions are still"
                    + " protected here. Rebuild it, then refresh this assignment plan.");
        }
      if (table(c, "course_schedule_state"))
        try (var s = c.createStatement();
            var r = s.executeQuery("SELECT json FROM course_schedule_state WHERE id=1")) {
          if (r.next()) {
            var schedule = AssignmentReview.JSON.readTree(r.getString(1));
            var selected = new HashSet<String>();
            schedule.path("selected").forEach(n -> selected.add(n.asText()));
            if (!selected.isEmpty()) {
              var first = LocalDate.parse(schedule.path("startDate").asText());
              var last = LocalDate.parse(schedule.path("endDate").asText());
              var today = LocalDate.now(clock);
              if (first.isBefore(today)) first = today;
              if (last.isAfter(today.plusDays(180))) last = today.plusDays(180);
              for (var course : schedule.path("courses"))
                for (var option : course.path("options"))
                  if (selected.contains(option.path("id").asText()))
                    for (var meeting : option.path("meetings"))
                      for (var date = first; !date.isAfter(last); date = date.plusDays(1))
                        if (date.getDayOfWeek().getValue() == meeting.path("day").asInt())
                          busy.add(
                              new WorkloadPlanner.Busy(
                                  date.atTime(LocalTime.parse(meeting.path("start").asText())),
                                  date.atTime(LocalTime.parse(meeting.path("end").asText())),
                                  course.path("code").asText()));
            }
          }
        }
    }
    for (var booking :
        SharedCalendar.entries(
            url, LocalDate.now(clock), LocalDate.now(clock).plusDays(180), clock, false))
      if (!booking.kind().equals("Class")) busy.add(SharedCalendar.busy(booking));
    var root = AssignmentReview.JSON.createObjectNode();
    root.set("state", state);
    root.set(
        "plan",
        AssignmentReview.JSON.valueToTree(
            WorkloadPlanner.generate(state, busy, limits, examMinutes, clock, warnings)));
    root.put("today", LocalDate.now(clock).toString());
    root.put("now", LocalDateTime.now(clock).withSecond(0).withNano(0).toString());
    root.put("protectedCommitments", busy.size());
    root.put("sharedLimitDays", 0);
    return root;
  }

  public void action(JsonNode request) throws Exception {
    var state = load();
    if (!request.path("revision").isIntegralNumber()
        || request.path("revision").asLong() != state.path("revision").asLong())
      throw new IllegalArgumentException(
          "Another tab saved changes. Reload this page before saving; your last saved work is"
              + " safe.");
    String action = WorkloadPlanner.text(request, "action", 30);
    var data = request.path("data");
    var tasks = (ArrayNode) state.path("assignments");
    switch (action) {
      case "saveAssignment" -> {
        String id = data.path("id").asText();
        ObjectNode task = null;
        for (var t : tasks) if (t.path("id").asText().equals(id)) task = (ObjectNode) t;
        if (task == null) {
          if (!id.isEmpty())
            throw new IllegalArgumentException("That assignment no longer exists.");
          task = tasks.addObject();
          task.put("id", UUID.randomUUID().toString());
          task.put("paused", false);
          task.put("finished", false);
          task.put("archived", false);
        }
        for (String field : List.of("title", "course", "due", "estimate", "importance", "notes")) {
          if (!data.has(field))
            throw new IllegalArgumentException("Complete all assignment fields.");
          task.set(field, data.get(field));
        }
      }
      case "routine" -> {
        state.set("routine", data);
      }
      case "day" -> {
        String date = WorkloadPlanner.text(data, "date", 10);
        var exceptions = (ArrayNode) state.path("exceptions");
        for (int i = exceptions.size() - 1; i >= 0; i--)
          if (exceptions.get(i).path("date").asText().equals(date)) exceptions.remove(i);
        exceptions.add(data);
      }
      case "removeDay" -> {
        String date = WorkloadPlanner.text(data, "date", 10);
        var exceptions = (ArrayNode) state.path("exceptions");
        for (int i = exceptions.size() - 1; i >= 0; i--)
          if (exceptions.get(i).path("date").asText().equals(date)) exceptions.remove(i);
      }
      case "undoLog" -> {
        String id = WorkloadPlanner.text(data, "id", 80);
        var logs = (ArrayNode) state.path("logs");
        boolean found = false;
        for (int i = logs.size() - 1; i >= 0; i--)
          if (logs.get(i).path("id").asText().equals(id)) {
            logs.remove(i);
            found = true;
          }
        if (!found) throw new IllegalArgumentException("That work log no longer exists.");
      }
      case "log", "complete", "reopen", "pause", "archive", "restore" -> {
        String id = WorkloadPlanner.text(data, "id", 80);
        ObjectNode task = null;
        for (var t : tasks) if (t.path("id").asText().equals(id)) task = (ObjectNode) t;
        if (task == null) throw new IllegalArgumentException("Choose a valid assignment.");
        switch (action) {
          case "log" -> {
            if (task.path("archived").asBoolean() || task.path("finished").asBoolean())
              throw new IllegalArgumentException(
                  "Reopen or restore the assignment before logging work.");
            int amount = WorkloadPlanner.integer(data, "minutes", 1, 1440);
            if (amount > WorkloadPlanner.remaining(state, task))
              throw new IllegalArgumentException(
                  "That exceeds the remaining estimate. Increase the estimate first if more time"
                      + " was needed.");
            var log = ((ArrayNode) state.path("logs")).addObject();
            log.put("id", UUID.randomUUID().toString());
            log.put("assignmentId", id);
            log.put("minutes", amount);
            log.put("date", WorkloadPlanner.text(data, "date", 10));
            log.put("note", WorkloadPlanner.text(data, "note", 300));
          }
          case "complete" -> task.put("finished", true);
          case "reopen" -> task.put("finished", false);
          case "pause" -> task.put("paused", !task.path("paused").asBoolean());
          case "archive" -> task.put("archived", true);
          case "restore" -> task.put("archived", false);
        }
      }
      default -> throw new IllegalArgumentException("Unknown assignment action.");
    }
    WorkloadPlanner.validate(state, clock);
    long rev = state.path("revision").asLong();
    String json = AssignmentReview.JSON.writeValueAsString(state);
    try (var c = Database.open(url)) {
      if (rev == 0) {
        try (var s =
            c.prepareStatement(
                "INSERT OR IGNORE INTO workload_state(id,revision,json) VALUES(1,1,?)")) {
          s.setString(1, json);
          if (s.executeUpdate() != 1)
            throw new IllegalArgumentException("Another tab saved first. Reload before saving.");
        }
      } else
        try (var s =
            c.prepareStatement(
                "UPDATE workload_state SET revision=revision+1,json=? WHERE id=1 AND revision=?")) {
          s.setString(1, json);
          s.setLong(2, rev);
          if (s.executeUpdate() != 1)
            throw new IllegalArgumentException("Another tab saved first. Reload before saving.");
        }
    }
  }
}
