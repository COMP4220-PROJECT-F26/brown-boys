package com.studyplanner;

import static org.junit.Assert.*;

import com.fasterxml.jackson.databind.node.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class StudyTimeSetupTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();
  final Clock clock = Clock.fixed(Instant.parse("2026-11-27T17:00:00Z"), ZoneOffset.UTC);
  Path file;
  ExamRepository exams;
  TopicRepository topics;
  AvailabilityRepository availability;
  PlanRepository plans;
  StudyTimeSetup setup;
  long topic;

  @Before
  public void init() throws Exception {
    file = temp.newFile().toPath();
    exams = new ExamRepository(file);
    topics = new TopicRepository(file);
    availability = new AvailabilityRepository(file);
    plans = new PlanRepository(file);
    setup = new StudyTimeSetup(file, exams, topics, availability, plans, clock);
    long e = exams.save(new Exam("Calculus", LocalDate.of(2026, 12, 1), clock));
    topic = topics.save(new Topic(e, "Derivatives", 2, 180));
  }

  ObjectNode input() throws Exception {
    var n =
        AssignmentReview.JSON
            .createObjectNode()
            .put("revision", setup.snapshot().path("revision").asText())
            .put("from", "2026-11-27")
            .put("to", "2026-11-30")
            .put("start", "18:00")
            .put("minutes", 60);
    n.putArray("days").add(1).add(2).add(3).add(4).add(5).add(6).add(7);
    return n;
  }

  AvailabilitySlot slot(LocalDate date, int from, int until) {
    return new AvailabilitySlot(date, LocalTime.of(from, 0), LocalTime.of(until, 0));
  }

  @Test
  public void previewWritesNothingAndShowsAllSelectedDates() throws Exception {
    var r = setup.preview(input());
    assertEquals(4, r.path("dates").size());
    assertEquals(180, r.path("scheduled").asInt());
    assertTrue(availability.findLimits().isEmpty());
    assertTrue(plans.read().isEmpty());
  }

  @Test
  public void saveCreatesExactPreviewAndGeneratesWithoutAnotherButton() throws Exception {
    var d = input();
    var r = setup.preview(d);
    setup.save(d);
    assertEquals(4, availability.findLimits().size());
    var p = plans.read().orElseThrow();
    assertFalse(p.stale());
    assertEquals(
        r.path("scheduled").asInt(),
        p.sessions().stream().mapToInt(s -> s.session().minutes()).sum());
  }

  @Test
  public void addingHoursRepairsOldFiveMinuteTrapOnlyOnSelectedDay() throws Exception {
    var today = LocalDate.now(clock);
    availability.saveWindow(slot(today, 18, 20), 5);
    availability.saveWindow(slot(today.plusDays(1), 18, 20), 5);
    var d = input().put("to", today.toString()).put("minutes", 90);
    var p = setup.preview(d);
    assertEquals(120, p.path("dates").get(0).path("totalMinutes").asInt());
    setup.save(d);
    assertEquals(120, availability.findLimits().get(0).minutes());
    assertEquals(5, availability.findLimits().get(1).minutes());
  }

  @Test
  public void overlapsMergeAndDoNotCreateDuplicateWindows() throws Exception {
    availability.saveWindow(slot(LocalDate.now(clock), 18, 20), 120);
    setup.save(input().put("to", "2026-11-27").put("start", "19:00").put("minutes", 120));
    var rows = availability.findSlots(LocalDate.now(clock));
    assertEquals(1, rows.size());
    assertEquals(LocalTime.of(21, 0), rows.get(0).slot().end());
  }

  @Test
  public void pastStartIsSkippedWithoutSilentlyMovingTime() throws Exception {
    var d = input().put("start", "14:00");
    var r = setup.preview(d);
    assertEquals(3, r.path("dates").size());
    assertEquals(1, r.path("skipped").size());
    assertTrue(r.path("skipped").get(0).asText().contains("already passed"));
  }

  @Test
  public void noUsableDaysCannotBeSaved() throws Exception {
    var d = input().put("to", "2026-11-27").put("start", "09:00");
    assertThrows(IllegalArgumentException.class, () -> setup.save(d));
    assertTrue(availability.findLimits().isEmpty());
  }

  @Test
  public void examDaySkippedAndReported() throws Exception {
    var r = setup.preview(input().put("from", "2026-11-30").put("to", "2026-12-01"));
    assertEquals(1, r.path("dates").size());
    assertTrue(r.path("skipped").get(0).asText().contains("exam day"));
  }

  @Test
  public void pastRangeAndMidnightSessionsRejected() throws Exception {
    assertThrows(
        IllegalArgumentException.class, () -> setup.preview(input().put("from", "2026-11-26")));
    assertThrows(
        IllegalArgumentException.class,
        () -> setup.preview(input().put("start", "23:00").put("minutes", 120)));
    assertTrue(availability.findLimits().isEmpty());
  }

  @Test
  public void noWeekdaysAndDistantDatesRejected() throws Exception {
    var d = input();
    d.putArray("days");
    assertThrows(IllegalArgumentException.class, () -> setup.preview(d));
    assertThrows(
        IllegalArgumentException.class, () -> setup.preview(input().put("to", "2027-12-01")));
  }

  @Test
  public void stalePreviewCannotChangeNewerHours() throws Exception {
    var d = input();
    availability.saveWindow(slot(LocalDate.of(2026, 11, 29), 9, 10), 60);
    assertThrows(IllegalArgumentException.class, () -> setup.save(d));
    assertEquals(1, availability.findLimits().size());
  }

  @Test
  public void completedHistorySurvivesAndIsNotBookedAgain() throws Exception {
    availability.saveWindow(slot(LocalDate.now(clock), 18, 19), 60);
    var service = new PlanningService(exams, topics, availability, plans, clock);
    long id = service.generate().sessions().get(0).id();
    service.complete(id);
    setup.save(input().put("to", "2026-11-27").put("minutes", 120));
    var p = plans.read().orElseThrow();
    assertEquals(
        60,
        p.sessions().stream()
            .filter(s -> s.status() == PlanRepository.Status.COMPLETED)
            .mapToInt(s -> s.session().minutes())
            .sum());
    assertTrue(
        p.sessions().stream()
            .filter(s -> s.status() == PlanRepository.Status.PLANNED)
            .allMatch(s -> !s.session().start().isBefore(LocalDateTime.parse("2026-11-27T19:00"))));
  }

  @Test
  public void shortfallNamesTopicAndExplainsMissingEarlierDays() throws Exception {
    long e = exams.save(new Exam("Early exam", LocalDate.of(2026, 11, 28), clock));
    topics.save(new Topic(e, "Vectors", 1, 90));
    var r = setup.preview(input().put("from", "2026-11-29"));
    assertTrue(r.path("missing").toString().contains("No saved study days"));
    assertTrue(r.path("missing").toString().contains("Vectors"));
  }

  void classes() throws Exception {
    try (var c = Database.open("jdbc:sqlite:" + file);
        var q = c.createStatement()) {
      q.execute("CREATE TABLE course_schedule_state(id INTEGER,json TEXT)");
      try (var st = c.prepareStatement("INSERT INTO course_schedule_state VALUES(1,?)")) {
        st.setString(
            1,
            "{\"startDate\":\"2026-11-27\",\"endDate\":\"2026-12-01\",\"selected\":[\"o\"],\"courses\":[{\"options\":[{\"id\":\"o\",\"meetings\":[{\"day\":5,\"start\":\"18:00\",\"end\":\"19:00\"}]}]}]}");
        st.executeUpdate();
      }
    }
  }

  @Test
  public void classesAreExcludedByPreviewAndSavedExamPlan() throws Exception {
    classes();
    var d = input().put("to", "2026-11-27").put("minutes", 120);
    var r = setup.preview(d);
    assertEquals(60, r.path("classMinutesSkipped").asInt());
    assertEquals(60, r.path("scheduled").asInt());
    setup.save(d);
    assertEquals(
        LocalDateTime.parse("2026-11-27T19:00"),
        plans.read().orElseThrow().sessions().get(0).session().start());
  }

  @Test
  public void hiddenExamCapCannotReduceAssignmentCapacity() throws Exception {
    availability.saveWindow(slot(LocalDate.now(clock), 9, 10), 0);
    var workload = new WorkloadStore(file, clock);
    var d =
        AssignmentReview.JSON.createObjectNode().put("revision", 0).put("action", "saveAssignment");
    d.set(
        "data",
        AssignmentReview.JSON
            .createObjectNode()
            .put("id", "")
            .put("title", "Report")
            .put("course", "")
            .put("due", "2026-11-27T21:00")
            .put("estimate", 120)
            .put("importance", 2)
            .put("notes", ""));
    workload.action(d);
    assertEquals(120, workload.response().path("plan").path("scheduledMinutes").asInt());
  }

  @Test
  public void renderedWizardUsesSimpleSetupAndKeepsLegacyControls() throws Exception {
    String s = new AppView(exams, topics, availability, plans, clock).examError("");
    assertTrue(s.contains("id=\"simple-time\""));
    assertTrue(s.contains("class=\"old-time-controls\""));
    assertTrue(s.contains("/study-time/app.js"));
    assertTrue(s.contains("id=\"window-form\""));
  }

  @Test
  public void httpPreviewRejectsCrossOriginAndMalformedBodies() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/study-time", setup);
    server.start();
    try {
      var client = HttpClient.newHttpClient();
      String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/study-time";
      var req =
          HttpRequest.newBuilder(URI.create(base + "/preview"))
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString(input().toString()))
              .build();
      var r = client.send(req, HttpResponse.BodyHandlers.ofString());
      assertEquals(r.body(), 200, r.statusCode());
      var bad =
          HttpRequest.newBuilder(URI.create(base + "/save"))
              .header("Content-Type", "application/json")
              .header("Origin", "http://evil.example")
              .POST(HttpRequest.BodyPublishers.ofString(input().toString()))
              .build();
      assertEquals(403, client.send(bad, HttpResponse.BodyHandlers.ofString()).statusCode());
      var malformed =
          HttpRequest.newBuilder(URI.create(base + "/preview"))
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString("{"))
              .build();
      assertEquals(400, client.send(malformed, HttpResponse.BodyHandlers.ofString()).statusCode());
      assertTrue(availability.findLimits().isEmpty());
    } finally {
      server.stop(0);
    }
  }
}
