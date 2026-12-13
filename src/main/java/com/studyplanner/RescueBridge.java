package com.studyplanner;

import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Maps the real dated exam windows to the partner's weekly rescue engine, keeping root session IDs.
 */
public final class RescueBridge {
  final Path file;
  final String url;
  final Clock clock;
  final ExamRepository exams;
  final TopicRepository topics;
  final AvailabilityRepository availability;
  final PlanRepository plans;

  public RescueBridge(Path file, Clock clock) throws SQLException {
    this.file = file;
    url = "jdbc:sqlite:" + file.toAbsolutePath();
    this.clock = clock;
    exams = new ExamRepository(file);
    topics = new TopicRepository(file);
    availability = new AvailabilityRepository(file);
    plans = new PlanRepository(file);
    try (var c = Database.open(url);
        var q = c.createStatement()) {
      q.execute(
          "CREATE TABLE IF NOT EXISTS rescue_links(session_id INTEGER PRIMARY KEY REFERENCES"
              + " study_plan_sessions(id) ON DELETE CASCADE, source_missed_id INTEGER REFERENCES"
              + " study_plan_sessions(id) ON DELETE SET NULL,rescue_key TEXT UNIQUE NOT NULL)");
    }
  }

  String version() throws Exception {
    var b =
        new StringBuilder()
            .append(plans.read())
            .append(exams.findAll())
            .append(availability.findLimits());
    for (var e : exams.findAll()) b.append(topics.findByExam(e.id()));
    for (var d : availability.findLimits()) b.append(availability.findSlots(d.date()));
    try (var c = Database.open(url)) {
      b.append(SharedCalendar.saved(c, "course_schedule_state"))
          .append(SharedCalendar.saved(c, "suite_state"));
      try (var q = c.createStatement();
          var r =
              q.executeQuery(
                  "SELECT session_id,source_missed_id,rescue_key FROM rescue_links ORDER BY"
                      + " session_id")) {
        while (r.next())
          b.append(r.getLong(1))
              .append('/')
              .append(r.getLong(2))
              .append('/')
              .append(r.getString(3));
      }
    }
    return HexFormat.of()
        .formatHex(
            MessageDigest.getInstance("SHA-256")
                .digest(b.toString().getBytes(StandardCharsets.UTF_8)));
  }

  Map<Long, String[]> links() throws SQLException {
    var map = new HashMap<Long, String[]>();
    try (var c = Database.open(url);
        var q = c.createStatement();
        var r = q.executeQuery("SELECT session_id,source_missed_id,rescue_key FROM rescue_links")) {
      while (r.next()) map.put(r.getLong(1), new String[] {r.getString(2), r.getString(3)});
    }
    return map;
  }

  public ObjectNode overview() throws Exception {
    var root =
        SuiteJson.JSON
            .createObjectNode()
            .put("version", version())
            .put(
                "week",
                LocalDate.now(clock)
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .toString());
    var saved = plans.read();
    root.put("hasPlan", saved.isPresent());
    root.put("stale", saved.map(PlanRepository.SavedPlan::stale).orElse(false));
    var array = root.putArray("sessions");
    var links = links();
    if (saved.isPresent())
      for (var row : saved.orElseThrow().sessions()) {
        var s = row.session();
        var item =
            array
                .addObject()
                .put("id", row.id())
                .put("exam", s.task().examName())
                .put("topic", s.task().topicName())
                .put("topicId", s.task().topicId())
                .put("start", s.start().toString())
                .put("end", s.end().toString())
                .put("minutes", s.minutes())
                .put("status", row.status().name())
                .put("ended", !s.end().isAfter(LocalDateTime.now(clock)));
        if (links.containsKey(row.id())) item.put("sourceMissedId", links.get(row.id())[0]);
      }
    return root;
  }

  record Draft(
      RescueResult result,
      Map<String, StudyPlanner.Task> tasks,
      List<PlanRepository.SavedSession> original,
      Set<String> fake,
      String version) {}

  Draft compute(JsonNode data) throws Exception {
    String expected = WorkloadPlanner.text(data, "version", 100);
    if (!expected.equals(version()))
      throw new IllegalArgumentException(
          "The study plan or calendar changed. Refresh Rescue, then preview again.");
    var saved =
        plans
            .read()
            .orElseThrow(() -> new IllegalArgumentException("Build an exam study plan first."));
    if (saved.stale())
      throw new IllegalArgumentException(
          "Your exam details or calendar changed. Update the exam study plan first, then return to"
              + " Rescue.");
    var week = LocalDate.parse(WorkloadPlanner.text(data, "week", 10));
    var current = LocalDate.now(clock).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    if (week.getDayOfWeek() != DayOfWeek.MONDAY
        || week.isBefore(current)
        || week.isAfter(current.plusWeeks(26)))
      throw new IllegalArgumentException("Choose this week or a later Monday within 26 weeks.");
    int chunk = WorkloadPlanner.integer(data, "minutes", 5, 180);
    if (chunk % 5 != 0) throw new IllegalArgumentException("Use a block length in 5-minute steps.");
    String selected = data.path("missedId").asText();
    var now = LocalDateTime.now(clock);
    var weekEnd = week.plusDays(6);
    for (var row : saved.sessions())
      if (row.status() == PlanRepository.Status.PLANNED && !row.session().end().isAfter(now))
        throw new IllegalArgumentException(
            "Some study sessions have ended without a status. Mark each completed or missed before"
                + " rebuilding a week.");
    var tasks = new LinkedHashMap<String, StudyPlanner.Task>();
    var goals = new ArrayList<WorkItem>();
    for (var e : exams.findAll())
      for (var t : topics.findByExam(e.id())) {
        String id = "topic" + t.id();
        tasks.put(
            id,
            new StudyPlanner.Task(
                e.id(),
                t.id(),
                e.name(),
                t.name(),
                e.examDate(),
                t.confidence(),
                t.requiredMinutes()));
        goals.add(
            new WorkItem(
                id, e.name(), t.name(), e.examDate(), t.requiredMinutes(), t.confidence()));
      }
    for (var row : saved.sessions()) {
      var task = row.session().task();
      String id = "topic" + task.topicId();
      if (!tasks.containsKey(id)) {
        int completed =
            saved.sessions().stream()
                .filter(x ->
                    x.session().task().topicId() == task.topicId()
                        && x.status() == PlanRepository.Status.COMPLETED)
                .mapToInt(x -> x.session().minutes())
                .sum();
        tasks.put(id, task);
        goals.add(
            new WorkItem(
                id,
                task.examName(),
                task.topicName(),
                task.examDate(),
                completed,
                task.confidence()));
      }
    }
    var links = links();
    var original = new ArrayList<StudySession>();
    var protectedRows = new ArrayList<PlanRepository.SavedSession>();
    for (var row : saved.sessions()) {
      String source =
          links.containsKey(row.id()) ? Objects.toString(links.get(row.id())[0], "") : "";
      var session =
          new StudySession(
              Long.toString(row.id()),
              "topic" + row.session().task().topicId(),
              row.session().start(),
              row.session().minutes(),
              SessionStatus.valueOf(row.status().name()),
              !source.isBlank(),
              source);
      original.add(session);
      var date = session.startsAt().toLocalDate();
      boolean inWeek = !date.isBefore(week) && !date.isAfter(weekEnd);
      boolean removed =
          row.status() == PlanRepository.Status.PLANNED
              && inWeek
              && (selected.isBlank() || source.equals(selected));
      if (!removed) protectedRows.add(row);
    }
    if (!selected.isBlank()
        && original.stream().noneMatch(s -> s.id().equals(selected) && s.status().isMissed()))
      throw new IllegalArgumentException("Choose a missed session to rescue.");
    var fake = new HashSet<String>();
    goals.add(new WorkItem("__busy", "Calendar", "Unavailable", weekEnd.plusDays(2), 0, 5));
    var windows = new EnumMap<DayOfWeek, Availability>(DayOfWeek.class);
    int counter = 0;
    for (int i = 0; i < 7; i++) {
      var date = week.plusDays(i);
      var limit = availability.findLimits().stream().filter(d -> d.date().equals(date)).findFirst();
      if (limit.isEmpty()) continue;
      var raw =
          availability.findSlots(date).stream()
              .map(AvailabilityRepository.SavedSlot::slot)
              .toList();
      if (raw.isEmpty()) continue;
      var keptBusy =
          protectedRows.stream()
              .filter(r -> r.status() != PlanRepository.Status.MISSED)
              .map(r ->
                  new WorkloadPlanner.Busy(
                      r.session().start(), r.session().end(), "Protected study"))
              .toList();
      var free = new ArrayList<WorkloadPlanner.Busy>();
      for (var slot : SharedCalendar.free(url, raw, clock))
        free.addAll(
            WorkloadPlanner.subtract(
                new WorkloadPlanner.Busy(
                    date.atTime(slot.start()), date.atTime(slot.end()), "Allowed"),
                keptBusy));
      long used =
          protectedRows.stream()
              .filter(r ->
                  r.status() != PlanRepository.Status.MISSED
                      && r.session().start().toLocalDate().equals(date))
              .mapToLong(r -> r.session().minutes())
              .sum();
      int budget = (int) Math.max(0, limit.orElseThrow().minutes() - used);
      var allowed = new ArrayList<WorkloadPlanner.Busy>();
      for (var gap : free) {
        var start = gap.start();
        if (start.isBefore(now))
          start =
              now.withSecond(0)
                  .withNano(0)
                  .plusMinutes(now.getSecond() > 0 || now.getNano() > 0 ? 1 : 0);
        if (!selected.isBlank()) {
          var missed =
              original.stream().filter(s -> s.id().equals(selected)).findFirst().orElseThrow();
          if (start.isBefore(missed.endsAt())) start = missed.endsAt();
        }
        if (!start.isBefore(gap.end()) || budget == 0) continue;
        int n = Math.min(budget, (int) Duration.between(start, gap.end()).toMinutes());
        if (n > 0) {
          allowed.add(new WorkloadPlanner.Busy(start, start.plusMinutes(n), "Rescue budget"));
          budget -= n;
        }
      }
      var start = raw.stream().map(AvailabilitySlot::start).min(LocalTime::compareTo).orElseThrow();
      var end = raw.stream().map(AvailabilitySlot::end).max(LocalTime::compareTo).orElseThrow();
      windows.put(date.getDayOfWeek(), new Availability(date.getDayOfWeek(), start, end, true));
      var unavailable =
          WorkloadPlanner.subtract(
              new WorkloadPlanner.Busy(date.atTime(start), date.atTime(end), "Day"), allowed);
      for (var gap : unavailable) {
        int minutes = (int) Duration.between(gap.start(), gap.end()).toMinutes();
        if (minutes > 0) {
          String id = "__blocked_" + (counter++);
          fake.add(id);
          original.add(
              new StudySession(id, "__busy", gap.start(), minutes, SessionStatus.COMPLETED, false));
        }
      }
    }
    RescueResult result =
        selected.isBlank()
            ? RescueEngine.rescue(goals, original, windows, week, now, chunk)
            : RescueEngine.rescueSelected(goals, original, windows, week, now, chunk, selected);
    return new Draft(result, tasks, saved.sessions(), fake, expected);
  }

  public ObjectNode preview(JsonNode data) throws Exception {
    var draft = compute(data);
    var out =
        SuiteJson.JSON
            .createObjectNode()
            .put("version", draft.version)
            .put("scheduled", draft.result.scheduledMinutes())
            .put("replaced", draft.result.discardedPlannedSessions());
    var rows = out.putArray("sessions");
    for (var s : draft.result.sessions())
      if (!draft.fake.contains(s.id())) {
        var t = draft.tasks.get(s.workId());
        rows.addObject()
            .put("id", s.id())
            .put("exam", t.examName())
            .put("topic", t.topicName())
            .put("start", s.startsAt().toString())
            .put("end", s.endsAt().toString())
            .put("minutes", s.minutes())
            .put("status", s.status().name())
            .put("replacementFor", s.sourceMissedSessionId());
      }
    var missing = out.putArray("missing");
    draft
        .result
        .remainingMinutes()
        .forEach((id, n) -> {
          if (n > 0 && draft.tasks.containsKey(id)) {
            var t = draft.tasks.get(id);
            missing
                .addObject()
                .put("exam", t.examName())
                .put("topic", t.topicName())
                .put("minutes", n);
          }
        });
    return out;
  }

  public synchronized void save(JsonNode data) throws Exception {
    var draft = compute(data);
    try (var c = Database.open(url)) {
      c.setAutoCommit(false);
      try {
        try (var q = c.createStatement()) {
          q.executeUpdate("UPDATE study_plan_state SET dirty=dirty WHERE 0");
        }
        if (!draft.version.equals(version()))
          throw new IllegalArgumentException("The plan changed. Preview again before saving.");
        var keys = new HashMap<String, Long>();
        try (var q = c.createStatement();
            var r = q.executeQuery("SELECT rescue_key,session_id FROM rescue_links")) {
          while (r.next()) keys.put(r.getString(1), r.getLong(2));
        }
        var keep = new HashSet<Long>();
        for (var s : draft.result.sessions()) {
          if (draft.fake.contains(s.id())) continue;
          long id;
          try {
            id = Long.parseLong(s.id());
            keep.add(id);
            continue;
          } catch (NumberFormatException ignored) {
          }
          var t = draft.tasks.get(s.workId());
          Long old = keys.get(s.id());
          String sql =
              old == null
                  ? "INSERT INTO"
                        + " study_plan_sessions(exam_id,topic_id,exam_name,topic_name,exam_date,confidence,remaining_minutes,starts_at,minutes,status)"
                        + " VALUES(?,?,?,?,?,?,?,?,?,'PLANNED')"
                  : "UPDATE study_plan_sessions SET"
                        + " exam_id=?,topic_id=?,exam_name=?,topic_name=?,exam_date=?,confidence=?,remaining_minutes=?,starts_at=?,minutes=?"
                        + " WHERE id=? AND status='PLANNED'";
          try (var q = c.prepareStatement(sql)) {
            q.setLong(1, t.examId());
            q.setLong(2, t.topicId());
            q.setString(3, t.examName());
            q.setString(4, t.topicName());
            q.setString(5, t.examDate().toString());
            q.setInt(6, t.confidence());
            q.setInt(7, t.remainingMinutes());
            q.setString(8, s.startsAt().toString());
            q.setInt(9, s.minutes());
            if (old != null) q.setLong(10, old);
            q.executeUpdate();
          }
          if (old == null)
            try (var q = c.createStatement();
                var r = q.executeQuery("SELECT last_insert_rowid()")) {
              r.next();
              id = r.getLong(1);
            }
          else id = old;
          try (var q =
              c.prepareStatement(
                  "INSERT INTO rescue_links(session_id,source_missed_id,rescue_key) VALUES(?,?,?)"
                      + " ON CONFLICT(session_id) DO UPDATE SET"
                      + " source_missed_id=excluded.source_missed_id,rescue_key=excluded.rescue_key")) {
            q.setLong(1, id);
            if (s.sourceMissedSessionId().isBlank()) q.setNull(2, Types.INTEGER);
            else q.setLong(2, Long.parseLong(s.sourceMissedSessionId()));
            q.setString(3, s.id());
            q.executeUpdate();
          }
          keep.add(id);
        }
        for (var old : draft.original)
          if (old.status() == PlanRepository.Status.PLANNED && !keep.contains(old.id()))
            try (var q =
                c.prepareStatement(
                    "DELETE FROM study_plan_sessions WHERE id=? AND status='PLANNED'")) {
              q.setLong(1, old.id());
              q.executeUpdate();
            }
        recompute(c);
        try (var q =
            c.prepareStatement(
                "UPDATE study_plan_state SET generated_at=?,dirty=0 WHERE singleton=1")) {
          q.setString(1, clock.instant().toString());
          q.executeUpdate();
        }
        c.commit();
      } catch (Exception e) {
        c.rollback();
        throw e;
      }
    }
  }

  static void recompute(Connection c) throws SQLException {
    try (var q = c.createStatement()) {
      q.executeUpdate("DELETE FROM study_plan_shortfalls");
      q.executeUpdate(
          "INSERT INTO"
              + " study_plan_shortfalls(exam_id,topic_id,exam_name,topic_name,exam_date,confidence,remaining_minutes,minutes)"
              + " SELECT"
              + " e.id,t.id,e.name,t.name,e.exam_date,t.confidence,t.required_minutes,t.required_minutes-COALESCE((SELECT"
              + " SUM(s.minutes) FROM study_plan_sessions s WHERE s.topic_id=t.id AND s.status IN"
              + " ('PLANNED','COMPLETED')),0) FROM topics t JOIN exams e ON e.id=t.exam_id WHERE"
              + " t.required_minutes>COALESCE((SELECT SUM(s.minutes) FROM study_plan_sessions s"
              + " WHERE s.topic_id=t.id AND s.status IN ('PLANNED','COMPLETED')),0)");
    }
  }

  public synchronized void status(JsonNode data) throws Exception {
    String expected = WorkloadPlanner.text(data, "version", 100);
    if (!expected.equals(version()))
      throw new IllegalArgumentException("The plan changed. Refresh before updating a session.");
    long id = data.path("id").asLong(-1);
    String next = WorkloadPlanner.text(data, "status", 20);
    if (next.equals("COMPLETED")) {
      new PlanningService(exams, topics, availability, plans, clock).complete(id);
      return;
    }
    if (!next.equals("MISSED")) throw new IllegalArgumentException("Choose completed or missed.");
    var saved = plans.read().orElseThrow();
    if (saved.stale())
      throw new IllegalArgumentException("Update the exam plan before changing session statuses.");
    var session =
        saved.sessions().stream()
            .filter(s -> s.id() == id && s.status() == PlanRepository.Status.PLANNED)
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Choose a planned session."));
    if (session.session().end().isAfter(LocalDateTime.now(clock)))
      throw new IllegalArgumentException(
          "A session can be marked missed after its scheduled end. Future sessions can be"
              + " rearranged by rebuilding a week.");
    try (var c = Database.open(url)) {
      c.setAutoCommit(false);
      try {
        try (var q =
            c.prepareStatement(
                "UPDATE study_plan_sessions SET status='MISSED' WHERE id=? AND status='PLANNED'")) {
          q.setLong(1, id);
          if (q.executeUpdate() != 1)
            throw new IllegalArgumentException("The session changed. Refresh and try again.");
        }
        recompute(c);
        c.commit();
      } catch (Exception e) {
        c.rollback();
        throw e;
      }
    }
  }
}
