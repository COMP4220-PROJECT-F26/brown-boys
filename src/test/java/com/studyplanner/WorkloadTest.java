package com.studyplanner;

import static org.junit.Assert.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class WorkloadTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();
  final Clock clock = Clock.fixed(Instant.parse("2026-11-27T17:00:00Z"), ZoneOffset.UTC);

  WorkloadStore store() throws Exception {
    return new WorkloadStore(temp.newFile().toPath(), clock);
  }

  ObjectNode state() throws Exception {
    return store().load();
  }

  ObjectNode task(ObjectNode s, String id, String due, int estimate) {
    return ((ArrayNode) s.path("assignments"))
        .addObject()
        .put("id", id)
        .put("title", id)
        .put("course", "COMP")
        .put("notes", "")
        .put("due", due)
        .put("estimate", estimate)
        .put("importance", 2)
        .put("paused", false)
        .put("finished", false)
        .put("archived", false);
  }

  WorkloadPlanner.Plan plan(ObjectNode s) {
    return WorkloadPlanner.generate(s, List.of(), Map.of(), Map.of(), clock, List.of());
  }

  ObjectNode request(WorkloadStore s, String action, JsonNode data) throws Exception {
    var r =
        AssignmentReview.JSON
            .createObjectNode()
            .put("revision", s.load().path("revision").asLong())
            .put("action", action);
    r.set("data", data);
    return r;
  }

  void action(WorkloadStore s, String a, JsonNode d) throws Exception {
    s.action(request(s, a, d));
  }

  ObjectNode data() {
    return AssignmentReview.JSON.createObjectNode();
  }

  String add(WorkloadStore s, int minutes) throws Exception {
    var d =
        data()
            .put("id", "")
            .put("title", "Report")
            .put("course", "")
            .put("due", "2026-11-28T20:00")
            .put("estimate", minutes)
            .put("importance", 2)
            .put("notes", "");
    action(s, "saveAssignment", d);
    return s.load().path("assignments").get(0).path("id").asText();
  }

  @Test
  public void emptyPlanNeedsNoSetup() throws Exception {
    assertEquals(0, plan(state()).scheduledMinutes());
  }

  @Test
  public void nearerDeadlineComesFirst() throws Exception {
    var s = state();
    task(s, "later", "2026-11-30T20:00", 60).put("importance", 3);
    task(s, "first", "2026-11-27T20:00", 60);
    assertEquals("first", plan(s).blocks().get(0).assignmentId());
  }

  @Test
  public void importanceBreaksMatchingDeadlines() throws Exception {
    var s = state();
    task(s, "low", "2026-11-27T20:00", 60).put("importance", 1);
    task(s, "high", "2026-11-27T20:00", 60).put("importance", 3);
    assertEquals("high", plan(s).blocks().get(0).assignmentId());
  }

  @Test
  public void exactDeadlineClipsLastBlock() throws Exception {
    var s = state();
    task(s, "a", "2026-11-27T18:25", 90);
    var p = plan(s);
    assertEquals(25, p.scheduledMinutes());
    assertEquals(65, p.unfit().get(0).minutes());
    assertEquals("2026-11-27T18:25", p.blocks().get(0).end());
  }

  @Test
  public void dailyBudgetSharedAcrossAssignments() throws Exception {
    var s = state();
    task(s, "a", "2026-11-27T22:00", 90);
    task(s, "b", "2026-11-27T22:00", 90);
    var p = plan(s);
    assertEquals(120, p.scheduledMinutes());
    assertEquals(60, p.unfit().get(0).minutes());
  }

  @Test
  public void usesFollowingWeekdaysThroughDeadline() throws Exception {
    var s = state();
    task(s, "a", "2026-11-30T21:00", 240);
    var p = plan(s);
    assertEquals(240, p.scheduledMinutes());
    assertEquals("2026-11-30T18:00", p.blocks().get(3).start());
  }

  @Test
  public void overdueWorkDoesNotStealTime() throws Exception {
    var s = state();
    task(s, "old", "2026-11-26T20:00", 60);
    task(s, "new", "2026-11-27T20:00", 120);
    var p = plan(s);
    assertEquals(120, p.scheduledMinutes());
    assertTrue(p.unfit().get(0).reason().startsWith("Deadline passed"));
    assertEquals("new", p.blocks().get(0).assignmentId());
  }

  @Test
  public void pausesAndCompletionExcludeWork() throws Exception {
    var s = state();
    task(s, "p", "2026-11-27T20:00", 60).put("paused", true);
    task(s, "c", "2026-11-27T20:00", 60).put("finished", true);
    task(s, "a", "2026-11-27T20:00", 60).put("archived", true);
    assertEquals(0, plan(s).remainingMinutes());
  }

  @Test
  public void zeroOverrideMeansDayOff() throws Exception {
    var s = state();
    task(s, "a", "2026-11-27T20:00", 60);
    ((ArrayNode) s.path("exceptions"))
        .addObject()
        .put("date", "2026-11-27")
        .put("start", "18:00")
        .put("end", "21:00")
        .put("minutes", 0);
    assertEquals(0, plan(s).scheduledMinutes());
  }

  @Test
  public void overrideCanAddWeekend() throws Exception {
    var s = state();
    ((ObjectNode) s.path("routine")).putArray("days");
    task(s, "a", "2026-11-28T20:00", 60);
    ((ArrayNode) s.path("exceptions"))
        .addObject()
        .put("date", "2026-11-28")
        .put("start", "09:00")
        .put("end", "10:00")
        .put("minutes", 60);
    assertEquals("2026-11-28T09:00", plan(s).blocks().get(0).start());
  }

  @Test
  public void overlappingCommitmentsAreMerged() throws Exception {
    var s = state();
    task(s, "a", "2026-11-27T21:00", 120);
    var start = LocalDateTime.parse("2026-11-27T18:00");
    var p =
        WorkloadPlanner.generate(
            s,
            List.of(
                new WorkloadPlanner.Busy(start, start.plusMinutes(50), "Class"),
                new WorkloadPlanner.Busy(start.plusMinutes(20), start.plusMinutes(80), "Exam")),
            Map.of(),
            Map.of(),
            clock,
            List.of());
    assertEquals("2026-11-27T19:20", p.blocks().get(0).start());
    assertEquals(100, p.scheduledMinutes());
  }

  @Test
  public void examDailyCapDoesNotSecretlyReduceAssignmentBudget() throws Exception {
    var s = state();
    task(s, "a", "2026-11-27T21:00", 120);
    var p =
        WorkloadPlanner.generate(
            s,
            List.of(),
            Map.of(LocalDate.now(clock), 90),
            Map.of(LocalDate.now(clock), 60),
            clock,
            List.of());
    assertEquals(120, p.scheduledMinutes());
  }

  @Test
  public void loggedTimeReducesWorkAndTodayBudget() throws Exception {
    var s = state();
    task(s, "a", "2026-11-27T21:00", 180);
    ((ArrayNode) s.path("logs"))
        .addObject()
        .put("id", "l")
        .put("assignmentId", "a")
        .put("minutes", 30)
        .put("date", "2026-11-27")
        .put("note", "");
    var p = plan(s);
    assertEquals(150, p.remainingMinutes());
    assertEquals(90, p.scheduledMinutes());
    assertEquals(60, p.unfit().get(0).minutes());
  }

  @Test
  public void roundsCurrentTimeUpWithoutPastSessions() throws Exception {
    var s = state();
    task(s, "a", "2026-11-27T20:00", 60);
    var c = Clock.fixed(Instant.parse("2026-11-27T18:00:20Z"), ZoneOffset.UTC);
    var p = WorkloadPlanner.generate(s, List.of(), Map.of(), Map.of(), c, List.of());
    assertEquals("2026-11-27T18:01", p.blocks().get(0).start());
  }

  @Test
  public void malformedTimesAndDistantDeadlinesRejected() throws Exception {
    var s = state();
    var t = task(s, "a", "2027-12-01T20:00", 60);
    assertThrows(IllegalArgumentException.class, () -> plan(s));
    t.put("due", "2026-11-27T20:00");
    ((ObjectNode) s.path("routine")).put("start", "25:00");
    assertThrows(IllegalArgumentException.class, () -> plan(s));
  }

  @Test
  public void durationConservedAndNoOverlapsWithManyTasks() throws Exception {
    var s = state();
    for (int i = 0; i < 40; i++) task(s, "a" + i, "2026-12-02T20:00", i * 7 + 3);
    var p = plan(s);
    assertEquals(
        p.remainingMinutes(),
        p.scheduledMinutes() + p.unfit().stream().mapToInt(WorkloadPlanner.Unfit::minutes).sum());
    for (int i = 1; i < p.blocks().size(); i++)
      assertTrue(p.blocks().get(i).start().compareTo(p.blocks().get(i - 1).end()) >= 0);
    for (var b : p.blocks()) assertTrue(b.minutes() > 0 && b.minutes() <= 45);
  }

  @Test
  public void savesAndReloadsAfterRestart() throws Exception {
    Path file = temp.newFile().toPath();
    var s = new WorkloadStore(file, clock);
    add(s, 120);
    assertEquals(
        120,
        new WorkloadStore(file, clock).response().path("plan").path("remainingMinutes").asInt());
  }

  @Test
  public void staleTabCannotOverwriteSavedState() throws Exception {
    var s = store();
    var stale = request(s, "routine", s.load().path("routine"));
    add(s, 120);
    assertThrows(IllegalArgumentException.class, () -> s.action(stale));
    assertEquals(1, s.load().path("assignments").size());
  }

  @Test
  public void logUndoAndEstimateGuardPersistAtomically() throws Exception {
    var s = store();
    String id = add(s, 120);
    action(
        s,
        "log",
        data().put("id", id).put("minutes", 30).put("date", "2026-11-27").put("note", "Intro"));
    var t = (ObjectNode) s.load().path("assignments").get(0);
    t.put("estimate", 20);
    assertThrows(IllegalArgumentException.class, () -> action(s, "saveAssignment", t));
    assertEquals(120, s.load().path("assignments").get(0).path("estimate").asInt());
    String log = s.load().path("logs").get(0).path("id").asText();
    action(s, "undoLog", data().put("id", log));
    assertEquals(0, s.load().path("logs").size());
  }

  @Test
  public void futureAndExcessLogsRejected() throws Exception {
    var s = store();
    String id = add(s, 60);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            action(
                s,
                "log",
                data().put("id", id).put("minutes", 61).put("date", "2026-11-27").put("note", "")));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            action(
                s,
                "log",
                data().put("id", id).put("minutes", 10).put("date", "2026-11-28").put("note", "")));
    assertEquals(0, s.load().path("logs").size());
  }

  @Test
  public void completeDoesNotFabricateLoggedTime() throws Exception {
    var s = store();
    String id = add(s, 120);
    action(s, "complete", data().put("id", id));
    assertEquals(0, s.load().path("logs").size());
    assertEquals(0, s.response().path("plan").path("remainingMinutes").asInt());
    action(s, "reopen", data().put("id", id));
    assertEquals(120, s.response().path("plan").path("remainingMinutes").asInt());
  }

  @Test
  public void archiveRetainsHistoryAndRestoreWorks() throws Exception {
    var s = store();
    String id = add(s, 120);
    action(
        s,
        "log",
        data().put("id", id).put("minutes", 30).put("date", "2026-11-27").put("note", ""));
    action(s, "archive", data().put("id", id));
    assertEquals(1, s.load().path("logs").size());
    assertEquals(0, s.response().path("plan").path("remainingMinutes").asInt());
    action(s, "restore", data().put("id", id));
    assertEquals(90, s.response().path("plan").path("remainingMinutes").asInt());
  }

  @Test
  public void externalSchedulesAreReadWithoutBeingModified() throws Exception {
    Path file = temp.newFile().toPath();
    var s = new WorkloadStore(file, clock);
    add(s, 120);
    String schedule =
        "{\"startDate\":\"2026-11-27\",\"endDate\":\"2026-11-27\",\"selected\":[\"o\"],\"courses\":[{\"code\":\"COMP-1400\",\"options\":[{\"id\":\"o\",\"meetings\":[{\"day\":5,\"start\":\"18:00\",\"end\":\"19:00\"}]}]}]}";
    try (var c = Database.open("jdbc:sqlite:" + file);
        var q = c.createStatement()) {
      q.execute("CREATE TABLE study_plan_sessions(starts_at TEXT,minutes INTEGER,status TEXT)");
      q.execute("INSERT INTO study_plan_sessions VALUES('2026-11-27T19:00',30,'PLANNED')");
      q.execute("CREATE TABLE study_days(study_date TEXT,daily_limit INTEGER)");
      q.execute("INSERT INTO study_days VALUES('2026-11-27',90)");
      q.execute("CREATE TABLE study_plan_state(singleton INTEGER,dirty INTEGER)");
      q.execute("INSERT INTO study_plan_state VALUES(1,1)");
      q.execute("CREATE TABLE course_schedule_state(id INTEGER,json TEXT)");
      try (var st = c.prepareStatement("INSERT INTO course_schedule_state VALUES(1,?)")) {
        st.setString(1, schedule);
        st.executeUpdate();
      }
    }
    var r = s.response();
    assertEquals("2026-11-27T19:30", r.path("plan").path("blocks").get(0).path("start").asText());
    assertEquals(90, r.path("plan").path("scheduledMinutes").asInt());
    assertEquals(1, r.path("plan").path("warnings").size());
    try (var c = Database.open("jdbc:sqlite:" + file);
        var q = c.createStatement();
        var rs = q.executeQuery("SELECT json FROM course_schedule_state")) {
      assertTrue(rs.next());
      assertEquals(schedule, rs.getString(1));
    }
  }

  @Test
  public void httpValidatesOriginBodyAndServesResources() throws Exception {
    var s = store();
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/workload", new WorkloadPage(s));
    server.start();
    try {
      String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/workload";
      var client = HttpClient.newHttpClient();
      for (String suffix : List.of("", "/app.js", "/style.css", "/state")) {
        var r =
            client.send(
                HttpRequest.newBuilder(URI.create(base + suffix)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode());
        if (suffix.equals("/state")) assertTrue(r.body().contains("scheduledMinutes"));
      }
      var bad =
          HttpRequest.newBuilder(URI.create(base + "/action"))
              .header("Origin", "http://evil.example")
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString("{}"))
              .build();
      assertEquals(403, client.send(bad, HttpResponse.BodyHandlers.ofString()).statusCode());
      var malformed =
          HttpRequest.newBuilder(URI.create(base + "/action"))
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString("{"))
              .build();
      assertEquals(400, client.send(malformed, HttpResponse.BodyHandlers.ofString()).statusCode());
      assertEquals(0, s.load().path("revision").asInt());
    } finally {
      server.stop(0);
    }
  }
}
