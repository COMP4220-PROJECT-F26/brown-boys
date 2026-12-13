package com.studyplanner;

import ca.uwindsor.studyplanner.grade.model.Assessment;
import ca.uwindsor.studyplanner.grade.model.GradeScenario;
import ca.uwindsor.studyplanner.grade.service.*;
import ca.uwindsor.studyplanner.group.model.*;
import ca.uwindsor.studyplanner.group.service.*;
import ca.uwindsor.studyplanner.mockexam.model.MockExam;
import ca.uwindsor.studyplanner.mockexam.service.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;

/** Web adapters for the team services. One database, bounded inputs, no independent TSV saves. */
public final class SuiteStore {
  final String url;
  final Path file;
  final Clock clock;
  final ExamRepository exams;
  final TopicRepository topics;
  final AvailabilityRepository availability;
  final PlanRepository plans;
  final WorkloadStore workload;
  final RescueBridge rescue;

  public SuiteStore(Path file, Clock clock) throws SQLException {
    this.file = file;
    this.url = "jdbc:sqlite:" + file.toAbsolutePath();
    this.clock = clock;
    exams = new ExamRepository(file);
    topics = new TopicRepository(file);
    availability = new AvailabilityRepository(file);
    plans = new PlanRepository(file);
    workload = new WorkloadStore(file, clock);
    rescue = new RescueBridge(file, clock);
    try (var c = Database.open(url);
        var q = c.createStatement()) {
      q.execute(
          "CREATE TABLE IF NOT EXISTS suite_state(id INTEGER PRIMARY KEY CHECK(id=1),revision"
              + " INTEGER NOT NULL,json TEXT NOT NULL)");
    }
  }

  ObjectNode load(Connection c) throws Exception {
    try (var q = c.createStatement();
        var r = q.executeQuery("SELECT revision,json FROM suite_state WHERE id=1")) {
      if (r.next()) {
        var s = (ObjectNode) SuiteJson.JSON.readTree(r.getString(2));
        s.put("revision", r.getLong(1));
        return s;
      }
    }
    return (ObjectNode)
        SuiteJson.JSON.readTree(
            "{\"revision\":0,\"grade\":{\"courses\":[],\"assessments\":[],\"scenarios\":[]},\"group\":{\"groups\":[],\"members\":[],\"availability\":[],\"sessions\":[]},\"mock\":{\"exams\":[],\"attempts\":[]},\"meId\":\"\",\"examLinks\":{},\"hiddenAttempts\":[]}");
  }

  ObjectNode load() throws Exception {
    try (var c = Database.open(url)) {
      return load(c);
    }
  }

  static String text(JsonNode n, String field, int max) {
    return WorkloadPlanner.text(n, field, max);
  }

  static String required(JsonNode n, String field, int max) {
    String v = text(n, field, max);
    if (v.isBlank()) throw new IllegalArgumentException("Enter " + field + ".");
    return v;
  }

  static int number(JsonNode n, String key, int min, int max) {
    return WorkloadPlanner.integer(n, key, min, max);
  }

  static double percent(JsonNode n, String key) {
    if (!n.path(key).isNumber() || !Double.isFinite(n.path(key).asDouble()))
      throw new IllegalArgumentException("Enter a number for " + key + ".");
    double v = n.path(key).asDouble();
    Assessment.validatePercent(v, key);
    return v;
  }

  static Double nullablePercent(JsonNode n, String key) {
    return n.path(key).isNull() || n.path(key).isMissingNode() || n.path(key).asText().isBlank()
        ? null
        : percent(n, key);
  }

  static Map<String, Double> predictions(JsonNode n) {
    if (!n.isObject() || n.size() > 100)
      throw new IllegalArgumentException("Check your what-if scores.");
    var out = new LinkedHashMap<String, Double>();
    n.fields()
        .forEachRemaining(e -> {
          if (!e.getValue().isNumber())
            throw new IllegalArgumentException("What-if scores must be numbers.");
          double value = e.getValue().asDouble();
          Assessment.validatePercent(value, "What-if score");
          out.put(e.getKey(), value);
        });
    return out;
  }

  GradePlannerService grades(ObjectNode s) throws Exception {
    var data = new ca.uwindsor.studyplanner.grade.model.PlannerData();
    for (var n : s.path("grade").path("courses"))
      data.courses()
          .add(SuiteJson.JSON.treeToValue(n, ca.uwindsor.studyplanner.grade.model.Course.class));
    for (var n : s.path("grade").path("assessments"))
      data.assessments().add(SuiteJson.JSON.treeToValue(n, Assessment.class));
    for (var n : s.path("grade").path("scenarios"))
      data.scenarios().add(SuiteJson.JSON.treeToValue(n, GradeScenario.class));
    return new GradePlannerService(data, clock);
  }

  void putGrades(ObjectNode s, GradePlannerService g) {
    var out = SuiteJson.JSON.createObjectNode();
    out.set("courses", SuiteJson.JSON.valueToTree(g.data().courses()));
    out.set("assessments", SuiteJson.JSON.valueToTree(g.data().assessments()));
    out.set("scenarios", SuiteJson.JSON.valueToTree(g.data().scenarios()));
    s.set("grade", out);
  }

  ca.uwindsor.studyplanner.group.model.PlannerData groups(ObjectNode s) throws Exception {
    return SuiteJson.JSON.treeToValue(
        s.path("group"), ca.uwindsor.studyplanner.group.model.PlannerData.class);
  }

  MockMemoryStorage mockMemory(ObjectNode s) throws Exception {
    return new MockMemoryStorage(
        SuiteJson.JSON.treeToValue(
            s.path("mock"), ca.uwindsor.studyplanner.mockexam.model.PlannerData.class));
  }

  void persist(Connection c, ObjectNode s) throws Exception {
    for (String key : List.of("grade", "group", "mock"))
      for (var a : s.path(key))
        if (a.isArray() && a.size() > 1000)
          throw new IllegalArgumentException(
              "This tool has reached 1,000 saved entries. No new record was saved.");
    long revision = s.path("revision").asLong();
    String json = SuiteJson.JSON.writeValueAsString(s);
    if (revision == 0)
      try (var q =
          c.prepareStatement("INSERT OR IGNORE INTO suite_state(id,revision,json) VALUES(1,1,?)")) {
        q.setString(1, json);
        if (q.executeUpdate() != 1)
          throw new IllegalArgumentException("Another tab saved first. Refresh before saving.");
      }
    else
      try (var q =
          c.prepareStatement(
              "UPDATE suite_state SET revision=revision+1,json=? WHERE id=1 AND revision=?")) {
        q.setString(1, json);
        q.setLong(2, revision);
        if (q.executeUpdate() != 1)
          throw new IllegalArgumentException("Another tab saved first. Refresh before saving.");
      }
  }

  String version(ObjectNode s) throws Exception {
    StringBuilder value =
        new StringBuilder(s.toString()).append(plans.read()).append(exams.findAll());
    for (var e : exams.findAll()) value.append(topics.findByExam(e.id()));
    try (var c = Database.open(url)) {
      value
          .append(SharedCalendar.saved(c, "course_schedule_state"))
          .append(SharedCalendar.saved(c, "workload_state"));
    }
    value.append(availability.findLimits());
    for (var day : availability.findLimits()) value.append(availability.findSlots(day.date()));
    return HexFormat.of()
        .formatHex(
            MessageDigest.getInstance("SHA-256")
                .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
  }

  public synchronized ObjectNode response() throws Exception {
    var s = load();
    var mem = mockMemory(s);
    var service = new MockExamService(mem);
    if (service.synchronize(clock.instant()))
      try (var c = Database.open(url)) {
        s.set("mock", SuiteJson.JSON.valueToTree(mem.load()));
        persist(c, s);
        s = load();
      }
    var root = SuiteJson.JSON.createObjectNode();
    root.set("state", s);
    root.put("version", version(s));
    root.put("now", LocalDateTime.now(clock).toString());
    root.put("instant", clock.instant().toString());
    root.set("exams", SuiteJson.JSON.valueToTree(exams.findAll()));
    var names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
    for (var e : exams.findAll()) names.add(e.name());
    for (var n : s.path("grade").path("courses")) names.add(n.path("name").asText());
    for (var t : workload.load().path("assignments"))
      if (!t.path("course").asText().isBlank()) names.add(t.path("course").asText());
    try (var c = Database.open(url)) {
      var schedule = SharedCalendar.saved(c, "course_schedule_state");
      for (var n : schedule.path("inProgress")) names.add(n.asText());
      for (var n : schedule.path("courses")) names.add(n.path("code").asText());
    }
    root.set("courseSuggestions", SuiteJson.JSON.valueToTree(names));
    LocalDate today = LocalDate.now(clock);
    var entries = SharedCalendar.entries(url, today, today.plusDays(14), clock, true);
    root.set("calendar", SuiteJson.JSON.valueToTree(entries));
    var conflicts = root.putArray("calendarConflicts");
    for (int i = 0; i < entries.size() && conflicts.size() < 30; i++)
      for (int j = i + 1; j < entries.size(); j++) {
        var first = entries.get(i);
        var second = entries.get(j);
        if (SharedCalendar.overlaps(first, second)
            && !first.id().replace("active-", "").equals(second.id().replace("active-", "")))
          conflicts
              .addObject()
              .put("first", first.title())
              .put("second", second.title())
              .put(
                  "start",
                  first.start().isAfter(second.start())
                      ? first.start().toString()
                      : second.start().toString());
        if (conflicts.size() >= 30) break;
      }
    root.set("workload", workload.response());
    root.set("rescue", rescue.overview());
    return root;
  }

  public synchronized ObjectNode gradePreview(JsonNode data) throws Exception {
    var s = load();
    var g = grades(s);
    String courseId = required(data, "courseId", 80);
    var list = g.assessmentsFor(courseId);
    var predictions = predictions(data.path("predictions"));
    var result = SuiteJson.JSON.createObjectNode();
    result.set("current", SuiteJson.JSON.valueToTree(GradeCalculator.current(list)));
    result.set(
        "projection", SuiteJson.JSON.valueToTree(GradeCalculator.project(list, predictions)));
    result.set(
        "requirement",
        SuiteJson.JSON.valueToTree(
            GradeCalculator.required(
                list, predictions, data.path("solveForId").asText(), percent(data, "target"))));
    return result;
  }

  void assertNoConflict(LocalDateTime start, int minutes, String exceptPrefix) throws Exception {
    var candidate =
        new SharedCalendar.Entry(
            "candidate", "New booking", "Booking", start, start.plusMinutes(minutes));
    for (var e :
        SharedCalendar.entries(
            url, start.toLocalDate(), candidate.end().toLocalDate(), clock, true))
      if ((exceptPrefix == null
              || !e.id().equals(exceptPrefix) && !e.id().equals("active-" + exceptPrefix))
          && SharedCalendar.overlaps(candidate, e))
        throw new IllegalArgumentException(
            "That time overlaps "
                + e.kind()
                + ": "
                + e.title()
                + " ("
                + e.start()
                + " to "
                + e.end()
                + "). Choose another time.");
  }

  public synchronized ObjectNode groupFind(JsonNode data) throws Exception {
    var s = load();
    var groups = groups(s);
    var group = TimeFinderService.requireGroup(groups, required(data, "groupId", 80));
    if (s.path("meId").asText().isBlank() || !group.memberIds().contains(s.path("meId").asText()))
      throw new IllegalArgumentException(
          "Choose which member is you before finding times for your group.");
    var from = LocalDate.parse(text(data, "from", 10));
    var to = LocalDate.parse(text(data, "to", 10));
    if (from.isBefore(LocalDate.now(clock)))
      throw new IllegalArgumentException("Start the search today or later.");
    int minutes = number(data, "minutes", 15, 480);
    var busy = SharedCalendar.entries(url, from, to, clock, true);
    var options =
        TimeFinderService.find(
                groups, group.id(), from, to, minutes, LocalDateTime.now(clock), 10000)
            .stream()
            .filter(o -> {
              var e =
                  new SharedCalendar.Entry(
                      "option", "", "", o.date().atTime(o.start()), o.date().atTime(o.end()));
              return busy.stream().noneMatch(b -> SharedCalendar.overlaps(e, b));
            })
            .limit(50)
            .toList();
    var out = SuiteJson.JSON.createObjectNode();
    out.set("options", SuiteJson.JSON.valueToTree(options));
    out.put("version", version(s));
    return out;
  }

  public synchronized ObjectNode action(JsonNode request) throws Exception {
    var s = load();
    if (!request.path("version").asText().equals(version(s)))
      throw new IllegalArgumentException(
          "Saved work changed in another tab. Refresh this page before saving; your entered fields"
              + " have been kept.");
    String action = required(request, "action", 50);
    var d = request.path("data");
    boolean calendarChange = false;
    String location = "";
    try (var c = Database.open(url)) {
      c.setAutoCommit(false);
      try {
        // Take the SQLite writer lock, then check the version again before any cross-feature write.
        try (var q = c.createStatement()) {
          q.executeUpdate("UPDATE suite_state SET revision=revision WHERE 0");
        }
        if (!request.path("version").asText().equals(version(s)))
          throw new IllegalArgumentException("Saved work changed. Refresh before saving.");
        if (action.startsWith("grade.")) {
          var g = grades(s);
          switch (action) {
            case "grade.course" -> {
              String id = d.path("id").asText();
              String name = required(d, "name", 100);
              if (g.data().courses().stream()
                  .anyMatch(v -> !v.id().equals(id) && v.name().equalsIgnoreCase(name)))
                throw new IllegalArgumentException(
                    "That course already exists in the grade calculator.");
              if (id.isBlank()) g.addCourse(name);
              else g.renameCourse(id, name);
            }
            case "grade.deleteCourse" -> g.deleteCourse(required(d, "id", 80));
            case "grade.assessment" -> {
              String id = d.path("id").asText();
              if (id.isBlank())
                g.addAssessment(
                    required(d, "courseId", 80),
                    required(d, "name", 120),
                    required(d, "category", 80),
                    percent(d, "weight"),
                    nullablePercent(d, "actualGrade"));
              else
                g.updateAssessment(
                    id,
                    required(d, "name", 120),
                    required(d, "category", 80),
                    percent(d, "weight"),
                    nullablePercent(d, "actualGrade"));
            }
            case "grade.deleteAssessment" -> g.deleteAssessment(required(d, "id", 80));
            case "grade.scenario" ->
                g.saveScenario(
                    required(d, "courseId", 80),
                    required(d, "name", 100),
                    percent(d, "target"),
                    predictions(d.path("predictions")));
            case "grade.deleteScenario" -> g.deleteScenario(required(d, "id", 80));
            case "grade.plan" -> {
              String id = required(d, "assessmentId", 80);
              var assessment =
                  g.data().assessments().stream()
                      .filter(a -> a.id().equals(id))
                      .findFirst()
                      .orElseThrow(() -> new IllegalArgumentException("Assessment not found."));
              if (assessment.graded())
                throw new IllegalArgumentException("This assessment already has an actual grade.");
              var course =
                  g.data().courses().stream()
                      .filter(v -> v.id().equals(assessment.courseId()))
                      .findFirst()
                      .orElseThrow();
              String assignmentId = linkAssignment(c, assessment, course.name(), d);
              location = "/workload?assignment=" + assignmentId;
            }
            default -> throw new IllegalArgumentException("Unknown grade action.");
          }
          putGrades(s, g);
        } else if (action.startsWith("group.")) {
          var group = groups(s);
          switch (action) {
            case "group.save" -> {
              String id = d.path("id").asText();
              group =
                  id.isBlank()
                      ? GroupStudyService.addGroup(
                          group, required(d, "name", 100), required(d, "course", 100))
                      : GroupStudyService.editGroup(
                          group, id, required(d, "name", 100), required(d, "course", 100));
            }
            case "group.delete" -> {
              group = GroupStudyService.removeGroup(group, required(d, "id", 80));
              calendarChange = true;
            }
            case "group.member" -> {
              String memberName = required(d, "name", 100);
              group = GroupStudyService.addMember(group, required(d, "groupId", 80), memberName);
              if (d.path("isMe").asBoolean()) {
                s.put(
                    "meId",
                    group.members().stream()
                        .filter(m -> m.name().equalsIgnoreCase(memberName))
                        .findFirst()
                        .orElseThrow()
                        .id());
                calendarChange = true;
              }
            }
            case "group.removeMember" ->
                group =
                    GroupStudyService.removeMember(
                        group, required(d, "groupId", 80), required(d, "memberId", 80));
            case "group.me" -> {
              String id = required(d, "id", 80);
              if (group.members().stream().noneMatch(m -> m.id().equals(id)))
                throw new IllegalArgumentException("Choose your member entry.");
              s.put("meId", id);
              calendarChange = true;
            }
            case "group.availability" -> {
              String id = required(d, "memberId", 80);
              var start = CourseSchedule.time(text(d, "start", 5));
              var end = CourseSchedule.time(text(d, "end", 5));
              if (CourseSchedule.array(d, "days", 7).isEmpty())
                throw new IllegalArgumentException("Choose at least one weekday.");
              for (var day : CourseSchedule.array(d, "days", 7)) {
                int value = day.asInt();
                if (!day.isIntegralNumber() || value < 1 || value > 7)
                  throw new IllegalArgumentException("Choose weekdays.");
                group =
                    GroupStudyService.addAvailability(group, id, DayOfWeek.of(value), start, end);
              }
            }
            case "group.removeAvailability" ->
                group = GroupStudyService.removeAvailability(group, required(d, "id", 80));
            case "group.book" -> {
              String id = required(d, "groupId", 80);
              var definition = TimeFinderService.requireGroup(group, id);
              if (!definition.memberIds().contains(s.path("meId").asText()))
                throw new IllegalArgumentException(
                    "Choose yourself as a member of this group first.");
              var date = LocalDate.parse(text(d, "date", 10));
              var start = CourseSchedule.time(text(d, "start", 5));
              int minutes = number(d, "minutes", 15, 480);
              if (date.isAfter(LocalDate.now(clock).plusDays(180)))
                throw new IllegalArgumentException("Choose a meeting in the next 180 days.");
              assertNoConflict(date.atTime(start), minutes, null);
              group =
                  GroupStudyService.schedule(
                      group,
                      id,
                      required(d, "topic", 100),
                      date,
                      start,
                      minutes,
                      LocalDateTime.now(clock));
              calendarChange = true;
            }
            case "group.editMeeting" -> {
              String id = required(d, "id", 80);
              var date = LocalDate.parse(text(d, "date", 10));
              var start = CourseSchedule.time(text(d, "start", 5));
              int minutes = number(d, "minutes", 15, 480);
              assertNoConflict(date.atTime(start), minutes, "group:" + id);
              group =
                  GroupStudyService.editSession(
                      group,
                      id,
                      required(d, "topic", 100),
                      date,
                      start,
                      minutes,
                      LocalDateTime.now(clock));
              calendarChange = true;
            }
            case "group.cancel" -> {
              group = GroupStudyService.cancelSession(group, required(d, "id", 80));
              calendarChange = true;
            }
            default -> throw new IllegalArgumentException("Unknown group action.");
          }
          s.set("group", SuiteJson.JSON.valueToTree(group));
        } else if (action.startsWith("mock.")) {
          var memory = mockMemory(s);
          var service = new MockExamService(memory);
          service.synchronize(clock.instant());
          String id = d.path("id").asText();
          switch (action) {
            case "mock.save" -> {
              String course = required(d, "course", 80), title = required(d, "title", 120);
              String raw = d.path("scheduledFor").asText();
              boolean timed = !raw.isBlank();
              var when = timed ? LocalDateTime.parse(raw) : LocalDate.now(clock).atStartOfDay();
              int minutes = number(d, "duration", 1, 720),
                  questions = number(d, "questions", 1, 1000),
                  target = number(d, "target", 0, 100);
              var originalMock = id.isBlank() ? null : service.getExam(id);
              boolean changedTime =
                  originalMock == null
                      || !originalMock.hasScheduledTime()
                      || !originalMock.scheduledFor().equals(when)
                      || originalMock.durationMinutes() != minutes;
              if (timed && changedTime) {
                if (!when.isAfter(LocalDateTime.now(clock))
                    || when.toLocalDate().isAfter(LocalDate.now(clock).plusDays(180)))
                  throw new IllegalArgumentException(
                      "Choose a future planned start within 180 days, or leave it blank.");
                assertNoConflict(when, minutes, id.isBlank() ? null : "mock:" + id);
              }
              if (id.isBlank())
                id = service.addExam(course, title, when, minutes, questions, target, timed).id();
              else
                service.updateExam(
                    new MockExam(id, course, title, when, minutes, questions, target, timed));
              if (d.path("examId").isIntegralNumber() && d.path("examId").asLong() > 0) {
                long examId = d.path("examId").asLong();
                if (exams.findAll().stream().noneMatch(e -> e.id() == examId))
                  throw new IllegalArgumentException("Choose a saved exam.");
                var realExam =
                    exams.findAll().stream()
                        .filter(e -> e.id() == examId)
                        .findFirst()
                        .orElseThrow();
                if (timed && when.plusMinutes(minutes).isAfter(realExam.examDate().atStartOfDay()))
                  throw new IllegalArgumentException(
                      "Plan this practice before the linked exam day ("
                          + realExam.examDate()
                          + "), or remove that exam link.");
                ((ObjectNode) s.path("examLinks")).put(id, examId);
              } else ((ObjectNode) s.path("examLinks")).remove(id);
              calendarChange = true;
            }
            case "mock.release" -> {
              var e = service.getExam(id);
              service.updateExam(
                  new MockExam(
                      e.id(),
                      e.course(),
                      e.title(),
                      e.scheduledFor(),
                      e.durationMinutes(),
                      e.questionCount(),
                      e.targetPercent(),
                      false));
              calendarChange = true;
            }
            case "mock.archive" -> {
              var e = service.getExam(id);
              if (service
                  .activeAttempt()
                  .filter(attempt -> attempt.examId().equals(e.id()))
                  .isPresent())
                throw new IllegalArgumentException(
                    "Finish this practice attempt before archiving its exam.");
              service.updateExam(
                  new MockExam(
                      e.id(),
                      e.course(),
                      e.title(),
                      e.scheduledFor(),
                      e.durationMinutes(),
                      e.questionCount(),
                      e.targetPercent(),
                      false));
              if (!contains(s.path("archivedMockExams"), id))
                s.withArray("archivedMockExams").add(id);
              calendarChange = true;
            }
            case "mock.restoreExam" -> {
              service.getExam(id);
              var list = s.withArray("archivedMockExams");
              for (int i = list.size() - 1; i >= 0; i--)
                if (list.get(i).asText().equals(id)) list.remove(i);
            }
            case "mock.start" -> {
              if (contains(s.path("archivedMockExams"), id))
                throw new IllegalArgumentException(
                    "Restore this practice exam before starting it.");
              if (service.activeAttempt().isPresent())
                throw new IllegalStateException(
                    "Finish the current exam before starting another attempt.");
              var e = service.getExam(id);
              assertNoConflict(LocalDateTime.now(clock), e.durationMinutes(), "mock:" + id);
              service.start(id, clock.instant());
              calendarChange = true;
            }
            case "mock.pause" -> {
              if (d.has("answered"))
                service.updateAnswered(id, number(d, "answered", 0, 1000), clock.instant());
              service.pause(id, clock.instant());
              calendarChange = true;
            }
            case "mock.resume" -> {
              var a = service.getAttempt(id);
              var e = service.getExam(a.examId());
              int left = (int) Math.ceil(ExamTimer.remainingSeconds(e, a, clock.instant()) / 60.0);
              assertNoConflict(LocalDateTime.now(clock), Math.max(1, left), "mock:" + e.id());
              service.resume(id, clock.instant());
              calendarChange = true;
            }
            case "mock.answered" ->
                service.updateAnswered(id, number(d, "answered", 0, 1000), clock.instant());
            case "mock.finish" -> {
              if (d.has("answered"))
                service.updateAnswered(id, number(d, "answered", 0, 1000), clock.instant());
              service.finish(id, clock.instant());
              calendarChange = true;
            }
            case "mock.score" ->
                service.recordScore(
                    id, number(d, "answered", 0, 1000), number(d, "correct", 0, 1000));
            case "mock.hide" -> {
              var a = service.getAttempt(id);
              if (a.status().isActive())
                throw new IllegalArgumentException("Finish this timer before archiving it.");
              if (!contains(s.path("hiddenAttempts"), id))
                ((ArrayNode) s.path("hiddenAttempts")).add(id);
            }
            case "mock.restoreHistory" -> s.putArray("hiddenAttempts");
            default -> throw new IllegalArgumentException("Unknown mock-exam action.");
          }
          s.set("mock", SuiteJson.JSON.valueToTree(memory.load()));
        } else throw new IllegalArgumentException("Unknown tool action.");
        persist(c, s);
        if (calendarChange) SharedCalendar.dirty(c);
        c.commit();
      } catch (Exception e) {
        c.rollback();
        throw e;
      }
    }
    var result = response();
    if (!location.isBlank()) result.put("location", location);
    return result;
  }

  static boolean contains(JsonNode array, String id) {
    for (var n : array) if (n.asText().equals(id)) return true;
    return false;
  }

  String linkAssignment(Connection c, Assessment assessment, String course, JsonNode data)
      throws Exception {
    String id = "grade_" + assessment.id();
    var workload = this.workload.load();
    var tasks = (ArrayNode) workload.path("assignments");
    for (var t : tasks) if (t.path("id").asText().equals(id)) return id;
    var due = LocalDateTime.parse(required(data, "due", 16));
    if (!due.isAfter(LocalDateTime.now(clock)))
      throw new IllegalArgumentException("Choose the actual upcoming assignment deadline.");
    int estimate = number(data, "minutes", 1, 60000), importance = number(data, "importance", 1, 3);
    tasks
        .addObject()
        .put("id", id)
        .put("title", assessment.name())
        .put("course", course)
        .put("notes", "Linked to the grade calculator. Weight: " + assessment.weight() + "%.")
        .put("sourceAssessmentId", assessment.id())
        .put("due", due.toString())
        .put("estimate", estimate)
        .put("importance", importance)
        .put("paused", false)
        .put("finished", false)
        .put("archived", false);
    WorkloadPlanner.validate(workload, clock);
    long revision = workload.path("revision").asLong();
    String json = AssignmentReview.JSON.writeValueAsString(workload);
    if (revision == 0)
      try (var q =
          c.prepareStatement(
              "INSERT OR IGNORE INTO workload_state(id,revision,json) VALUES(1,1,?)")) {
        q.setString(1, json);
        if (q.executeUpdate() != 1)
          throw new IllegalArgumentException(
              "Assignment work changed. Refresh before creating the link.");
      }
    else
      try (var q =
          c.prepareStatement(
              "UPDATE workload_state SET revision=revision+1,json=? WHERE id=1 AND revision=?")) {
        q.setString(1, json);
        q.setLong(2, revision);
        if (q.executeUpdate() != 1)
          throw new IllegalArgumentException(
              "Assignment work changed. Refresh before creating the link.");
      }
    return id;
  }
}
