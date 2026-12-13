package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;

/** A reviewed, repeatable time setup that saves whole windows without a second hidden cap. */
public final class StudyTimeSetup implements HttpHandler {
  private final String url;
  private final ExamRepository exams;
  private final TopicRepository topics;
  private final AvailabilityRepository availability;
  private final PlanRepository plans;
  private final Clock clock;

  public StudyTimeSetup(
      Path file,
      ExamRepository e,
      TopicRepository t,
      AvailabilityRepository a,
      PlanRepository p,
      Clock c) {
    url = "jdbc:sqlite:" + file.toAbsolutePath();
    exams = e;
    topics = t;
    availability = a;
    plans = p;
    clock = c;
  }

  public static String wrap(String legacy) {
    int opening = legacy.indexOf('>') + 1,
        headingEnd = legacy.indexOf("</header>") + 9,
        footer = legacy.lastIndexOf("<footer");
    if (opening < 1 || headingEnd < 9 || footer < headingEnd) return legacy;
    return legacy.substring(0, opening)
        + """
        <link rel="stylesheet" href="/study-time/style.css">
        <header class="step-heading"><p class="eyebrow">STEP 3 OF 4</p><h2 id="time-heading" tabindex="-1">Choose when you want to study.</h2><p>Pick your days, a start time and how long. Check the preview, then save and build your plan.</p></header>
        <div id="simple-time"><p class="plan-notice">Loading your study times…</p></div>
        <details class="old-time-controls"><summary>Previous windows and advanced daily limits</summary>
        <p class="window-help">The simpler setup above uses the full windows you save. These controls are for reviewing old entries or setting a smaller exam-only daily maximum.</p>
        """
        + legacy.substring(headingEnd, footer)
        + "</details>"
        + legacy.substring(footer)
        + "<script src=\"/study-time/app.js\" defer></script>";
  }

  private static String classJson(Connection c) throws SQLException {
    try (var check =
            c.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type='table' AND name='course_schedule_state'");
        var r = check.executeQuery()) {
      if (!r.next()) return "{}";
    }
    try (var q = c.createStatement();
        var r = q.executeQuery("SELECT json FROM course_schedule_state WHERE id=1")) {
      return r.next() ? r.getString(1) : "{}";
    }
  }

  public static List<AvailabilitySlot> withoutClasses(String url, List<AvailabilitySlot> slots)
      throws SQLException {
    JsonNode schedule;
    try (var c = Database.open(url)) {
      try {
        schedule = AssignmentReview.JSON.readTree(classJson(c));
      } catch (IOException e) {
        throw new SQLException("The saved course timetable could not be read.", e);
      }
    }
    var selected = new HashSet<String>();
    schedule.path("selected").forEach(n -> selected.add(n.asText()));
    if (selected.isEmpty()) return List.copyOf(slots);
    try {
      var first = LocalDate.parse(schedule.path("startDate").asText());
      var last = LocalDate.parse(schedule.path("endDate").asText());
      var out = new ArrayList<AvailabilitySlot>();
      for (var slot : slots) {
        var occupied = new ArrayList<WorkloadPlanner.Busy>();
        var date = slot.date();
        if (!date.isBefore(first) && !date.isAfter(last))
          for (var course : schedule.path("courses"))
            for (var option : course.path("options"))
              if (selected.contains(option.path("id").asText()))
                for (var meeting : option.path("meetings"))
                  if (meeting.path("day").asInt() == date.getDayOfWeek().getValue())
                    occupied.add(
                        new WorkloadPlanner.Busy(
                            date.atTime(LocalTime.parse(meeting.path("start").asText())),
                            date.atTime(LocalTime.parse(meeting.path("end").asText())),
                            "Class"));
        for (var free :
            WorkloadPlanner.subtract(
                new WorkloadPlanner.Busy(
                    date.atTime(slot.start()), date.atTime(slot.end()), "Study"),
                occupied))
          out.add(new AvailabilitySlot(date, free.start().toLocalTime(), free.end().toLocalTime()));
      }
      return List.copyOf(out);
    } catch (RuntimeException e) {
      throw new SQLException("Check your saved class dates and times in Course schedules.", e);
    }
  }

  ObjectNode snapshot() throws Exception {
    var root = AssignmentReview.JSON.createObjectNode();
    var days = root.putArray("savedDays");
    for (var day : availability.findLimits()) {
      var node = days.addObject().put("date", day.date().toString()).put("limit", day.minutes());
      var windows = node.putArray("windows");
      for (var saved : availability.findSlots(day.date()))
        windows
            .addObject()
            .put("id", saved.id())
            .put("start", saved.slot().start().toString())
            .put("end", saved.slot().end().toString())
            .put("minutes", saved.slot().minutes());
    }
    var examRows = root.putArray("exams");
    for (var exam : exams.findAll()) {
      var node =
          examRows
              .addObject()
              .put("id", exam.id())
              .put("name", exam.name())
              .put("date", exam.examDate().toString());
      var items = node.putArray("topics");
      for (var t : topics.findByExam(exam.id()))
        items
            .addObject()
            .put("id", t.id())
            .put("name", t.name())
            .put("confidence", t.confidence())
            .put("minutes", t.requiredMinutes());
    }
    root.put("savedPlan", plans.read().map(Object::toString).orElse(""));
    try (var c = Database.open(url)) {
      root.put("classes", classJson(c));
    }
    String revision =
        HexFormat.of()
            .formatHex(
                MessageDigest.getInstance("SHA-256")
                    .digest(root.toString().getBytes(StandardCharsets.UTF_8)));
    root.remove(List.of("classes", "savedPlan"));
    root.put("revision", revision);
    root.put("today", LocalDate.now(clock).toString());
    root.put("now", LocalDateTime.now(clock).withSecond(0).withNano(0).toString());
    LocalDate last =
        exams.findAll().stream()
            .map(ExamRepository.SavedExam::examDate)
            .filter(d -> d.isAfter(LocalDate.now(clock)))
            .max(LocalDate::compareTo)
            .orElse(LocalDate.now(clock).plusDays(8))
            .minusDays(1);
    if (last.isAfter(LocalDate.now(clock).plusDays(180))) last = LocalDate.now(clock).plusDays(180);
    var from = LocalDate.now(clock);
    if (!LocalTime.now(clock).isBefore(LocalTime.of(18, 0))) from = from.plusDays(1);
    if (from.isAfter(last)) from = LocalDate.now(clock);
    root.put("defaultFrom", from.toString());
    root.put("defaultTo", last.toString());
    return root;
  }

  record Proposal(
      List<AvailabilitySlot> slots,
      List<DailyStudyLimit> limits,
      Set<LocalDate> changed,
      List<String> skipped) {}

  Proposal propose(JsonNode input) throws Exception {
    var now = LocalDateTime.now(clock);
    LocalDate from, to;
    LocalTime start;
    try {
      from = LocalDate.parse(WorkloadPlanner.text(input, "from", 10));
      to = LocalDate.parse(WorkloadPlanner.text(input, "to", 10));
      start = CourseSchedule.time(WorkloadPlanner.text(input, "start", 5));
    } catch (RuntimeException e) {
      throw new IllegalArgumentException("Choose valid dates and a start time.");
    }
    if (from.isBefore(now.toLocalDate())
        || to.isBefore(from)
        || to.isAfter(now.toLocalDate().plusDays(180)))
      throw new IllegalArgumentException(
          "Choose dates from today through the next 180 days, with the last date on or after the"
              + " first.");
    int duration = WorkloadPlanner.integer(input, "minutes", 15, 240);
    int endMinute = start.getHour() * 60 + start.getMinute() + duration;
    if (endMinute > 1439)
      throw new IllegalArgumentException(
          "That session would pass midnight. Choose an earlier start or a shorter duration.");
    var end = LocalTime.of(endMinute / 60, endMinute % 60);
    var weekdays = new HashSet<Integer>();
    for (var n : CourseSchedule.array(input, "days", 7))
      if (!n.isIntegralNumber() || n.asInt() < 1 || n.asInt() > 7 || !weekdays.add(n.asInt()))
        throw new IllegalArgumentException("Choose valid weekdays.");
    if (weekdays.isEmpty()) throw new IllegalArgumentException("Choose at least one weekday.");
    var latest =
        exams.findAll().stream()
            .map(ExamRepository.SavedExam::examDate)
            .max(LocalDate::compareTo)
            .orElseThrow(() -> new IllegalArgumentException("Save an exam and topic first."));
    var byDate = new TreeMap<LocalDate, List<AvailabilitySlot>>();
    var caps = new TreeMap<LocalDate, Integer>();
    for (var day : availability.findLimits()) {
      caps.put(day.date(), day.minutes());
      byDate.put(day.date(), new ArrayList<>());
      for (var saved : availability.findSlots(day.date())) byDate.get(day.date()).add(saved.slot());
    }
    var changed = new TreeSet<LocalDate>();
    var skipped = new ArrayList<String>();
    for (var date = from; !date.isAfter(to); date = date.plusDays(1)) {
      if (!weekdays.contains(date.getDayOfWeek().getValue())) continue;
      if (!date.isBefore(latest)) {
        skipped.add(date + ": on or after your last exam day; no study window added.");
        continue;
      }
      if (!date.atTime(start).isAfter(now)) {
        skipped.add(
            date + ": this start time has already passed; choose a later start or another day.");
        continue;
      }
      var list = new ArrayList<>(byDate.getOrDefault(date, List.of()));
      list.add(new AvailabilitySlot(date, start, end));
      list.sort(Comparator.comparing(AvailabilitySlot::start));
      var merged = new ArrayList<AvailabilitySlot>();
      for (var slot : list) {
        if (!merged.isEmpty() && !slot.start().isAfter(merged.getLast().end())) {
          var previous = merged.removeLast();
          merged.add(
              new AvailabilitySlot(
                  date,
                  previous.start(),
                  slot.end().isAfter(previous.end()) ? slot.end() : previous.end()));
        } else merged.add(slot);
      }
      byDate.put(date, merged);
      caps.put(date, merged.stream().mapToInt(AvailabilitySlot::minutes).sum());
      changed.add(date);
    }
    if (changed.isEmpty())
      throw new IllegalArgumentException(
          "None of those times can be added. Pick a future start time on a selected weekday before"
              + " an exam day.");
    return new Proposal(
        byDate.values().stream().flatMap(List::stream).toList(),
        caps.entrySet().stream().map(e -> new DailyStudyLimit(e.getKey(), e.getValue())).toList(),
        changed,
        skipped);
  }

  ObjectNode preview(JsonNode input) throws Exception {
    var current = snapshot();
    if (!input.path("revision").asText().equals(current.path("revision").asText()))
      throw new IllegalArgumentException(
          "Your saved details changed in another tab. Reload this page, then preview again.");
    var proposal = propose(input);
    var plan =
        new PlanningService(exams, topics, availability, plans, clock)
            .preview(proposal.slots, proposal.limits);
    var result = AssignmentReview.JSON.createObjectNode();
    result.put("revision", current.path("revision").asText());
    var dates = result.putArray("dates");
    for (var date : proposal.changed) {
      var row = dates.addObject().put("date", date.toString());
      var windows = row.putArray("windows");
      for (var slot : proposal.slots)
        if (slot.date().equals(date))
          windows
              .addObject()
              .put("start", slot.start().toString())
              .put("end", slot.end().toString());
      row.put(
          "totalMinutes",
          proposal.slots.stream()
              .filter(s -> s.date().equals(date))
              .mapToInt(AvailabilitySlot::minutes)
              .sum());
    }
    result.put("scheduled", plan.sessions().stream().mapToInt(StudyPlanner.Session::minutes).sum());
    result.put(
        "shortfall", plan.shortfalls().stream().mapToInt(StudyPlanner.Shortfall::minutes).sum());
    var sessions = result.putArray("sessions");
    for (var session : plan.sessions())
      sessions
          .addObject()
          .put("exam", session.task().examName())
          .put("topic", session.task().topicName())
          .put("start", session.start().toString())
          .put("end", session.end().toString())
          .put("minutes", session.minutes());
    var missing = result.putArray("missing");
    for (var item : plan.shortfalls()) {
      var row =
          missing
              .addObject()
              .put("exam", item.task().examName())
              .put("topic", item.task().topicName())
              .put("minutes", item.minutes());
      String reason =
          !item.task().examDate().isAfter(LocalDate.now(clock))
              ? "The exam is today or has passed. Update its date if needed."
              : proposal.slots.stream()
                      .noneMatch(s ->
                          s.date().isBefore(item.task().examDate())
                              && !s.date().isBefore(LocalDate.now(clock)))
                  ? "No saved study days fall before this exam. Add earlier days."
                  : "The usable hours before this exam are not enough for all remaining topics. Add"
                      + " more time before that date.";
      row.put("reason", reason);
    }
    var skipped = result.putArray("skipped");
    proposal.skipped.forEach(skipped::add);
    int
        raw =
            proposal.slots.stream()
                .filter(s -> proposal.changed.contains(s.date()))
                .mapToInt(AvailabilitySlot::minutes)
                .sum(),
        usable =
            availability.withoutClassMeetings(proposal.slots).stream()
                .filter(s -> proposal.changed.contains(s.date()))
                .mapToInt(AvailabilitySlot::minutes)
                .sum();
    result.put("classMinutesSkipped", raw - usable);
    return result;
  }

  void save(JsonNode input) throws Exception {
    preview(input);
    var proposal = propose(input);
    try (var c = Database.open(url)) {
      c.setAutoCommit(false);
      try {
        // Acquire the write lock before rechecking the snapshot to prevent simultaneous
        // replacements.
        try (var q = c.createStatement()) {
          q.executeUpdate("UPDATE study_days SET daily_limit=daily_limit WHERE 0");
        }
        if (!snapshot().path("revision").asText().equals(input.path("revision").asText()))
          throw new IllegalArgumentException("Saved times changed. Reload and preview again.");
        for (var date : proposal.changed) {
          try (var q = c.prepareStatement("DELETE FROM availability_slots WHERE study_date=?")) {
            q.setString(1, date.toString());
            q.executeUpdate();
          }
          try (var q =
              c.prepareStatement(
                  "INSERT INTO study_days(study_date,daily_limit) VALUES(?,?) ON"
                      + " CONFLICT(study_date) DO UPDATE SET daily_limit=excluded.daily_limit")) {
            q.setString(1, date.toString());
            q.setInt(
                2,
                proposal.limits.stream()
                    .filter(d -> d.date().equals(date))
                    .findFirst()
                    .orElseThrow()
                    .minutes());
            q.executeUpdate();
          }
          for (var slot : proposal.slots)
            if (slot.date().equals(date))
              try (var q =
                  c.prepareStatement(
                      "INSERT INTO availability_slots(study_date,start_minute,end_minute)"
                          + " VALUES(?,?,?)")) {
                q.setString(1, date.toString());
                q.setInt(2, slot.start().getHour() * 60 + slot.start().getMinute());
                q.setInt(3, slot.end().getHour() * 60 + slot.end().getMinute());
                q.executeUpdate();
              }
        }
        c.commit();
      } catch (Exception e) {
        c.rollback();
        throw e;
      }
    }
    new PlanningService(exams, topics, availability, plans, clock).generate();
  }

  public void handle(HttpExchange x) throws IOException {
    try {
      String path = x.getRequestURI().getPath(), method = x.getRequestMethod();
      if (path.equals("/study-time/state") && method.equals("GET")) {
        json(x, 200, snapshot());
        return;
      }
      String resource =
          Map.of("/study-time/app.js", "study-time.js", "/study-time/style.css", "study-time.css")
              .get(path);
      if (resource != null && method.equals("GET")) {
        try (var in = getClass().getResourceAsStream("/static/" + resource)) {
          if (in == null) throw new IOException();
          send(
              x,
              200,
              resource.endsWith("js") ? "text/javascript" : "text/css",
              new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        return;
      }
      if (!Set.of("/study-time/preview", "/study-time/save").contains(path)) {
        send(x, 404, "text/plain", "Page not found.");
        return;
      }
      if (!method.equals("POST")) {
        send(x, 405, "text/plain", "Use the study-time form.");
        return;
      }
      String origin = x.getRequestHeaders().getFirst("Origin"),
          type = x.getRequestHeaders().getFirst("Content-Type");
      if ("cross-site".equals(x.getRequestHeaders().getFirst("Sec-Fetch-Site"))
          || origin != null && !origin.equals("http://" + x.getRequestHeaders().getFirst("Host"))) {
        json(x, 403, Map.of("error", "Open the study-time form from Study Planner."));
        return;
      }
      if (type == null || !type.split(";")[0].strip().equalsIgnoreCase("application/json"))
        throw new IllegalArgumentException("Use the study-time form.");
      var body = x.getRequestBody().readNBytes(8193);
      if (body.length > 8192) throw new IllegalArgumentException("The form is too large.");
      JsonNode input;
      try {
        input = AssignmentReview.JSON.readTree(body);
      } catch (Exception e) {
        throw new IllegalArgumentException("The form could not be read.");
      }
      if (input == null || !input.isObject())
        throw new IllegalArgumentException("Invalid study-time form.");
      if (path.endsWith("preview")) json(x, 200, preview(input));
      else {
        save(input);
        json(x, 200, Map.of("location", "/?saved=plan#study-plan"));
      }
    } catch (IllegalArgumentException e) {
      json(x, 400, Map.of("error", e.getMessage()));
    } catch (Exception e) {
      json(
          x,
          500,
          Map.of(
              "error",
              "The change could not finish. Reload to check your saved times and plan before"
                  + " retrying. Your completed history is preserved."));
    } finally {
      x.close();
    }
  }

  private static void json(HttpExchange x, int status, Object value) throws IOException {
    send(x, status, "application/json", AssignmentReview.JSON.writeValueAsString(value));
  }

  private static void send(HttpExchange x, int status, String type, String text)
      throws IOException {
    byte[] b = text.getBytes(StandardCharsets.UTF_8);
    x.getResponseHeaders().set("Content-Type", type + "; charset=UTF-8");
    x.getResponseHeaders().set("Cache-Control", "no-store");
    x.sendResponseHeaders(status, b.length);
    x.getResponseBody().write(b);
  }
}
