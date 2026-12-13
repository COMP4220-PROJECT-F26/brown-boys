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

public class UnifiedIntegrationTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();

  static final class MutableClock extends Clock {
    Instant now = Instant.parse("2026-11-30T08:00:00Z");

    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    public Clock withZone(ZoneId zone) {
      return this;
    }

    public Instant instant() {
      return now;
    }

    void advance(long seconds) {
      now = now.plusSeconds(seconds);
    }
  }

  MutableClock clock;
  SuiteStore store;
  Path file;

  @Before
  public void init() throws Exception {
    clock = new MutableClock();
    file = temp.newFile().toPath();
    store = new SuiteStore(file, clock);
  }

  ObjectNode d() {
    return SuiteJson.JSON.createObjectNode();
  }

  ObjectNode act(String action, JsonNode data) throws Exception {
    var r = d().put("action", action).put("version", store.version(store.load()));
    r.set("data", data);
    return store.action(r);
  }

  String course() throws Exception {
    act("grade.course", d().put("name", "Calculus"));
    return store.load().path("grade").path("courses").get(0).path("id").asText();
  }

  String assessment(String course, String name, double weight, Double grade) throws Exception {
    var n =
        d().put("courseId", course).put("name", name).put("category", "Test").put("weight", weight);
    if (grade == null) n.putNull("actualGrade");
    else n.put("actualGrade", grade);
    act("grade.assessment", n);
    return store
        .load()
        .path("grade")
        .path("assessments")
        .get(store.load().path("grade").path("assessments").size() - 1)
        .path("id")
        .asText();
  }

  String mock(String start) throws Exception {
    act(
        "mock.save",
        d().put("course", "Calculus")
            .put("title", "Practice")
            .put("scheduledFor", start)
            .put("duration", 60)
            .put("questions", 20)
            .put("target", 80)
            .put("examId", 0));
    var list = store.load().path("mock").path("exams");
    return list.get(list.size() - 1).path("id").asText();
  }

  String group(String name) throws Exception {
    act("group.save", d().put("name", name).put("course", "Calculus"));
    var list = store.load().path("group").path("groups");
    return list.get(list.size() - 1).path("id").asText();
  }

  void members(String group) throws Exception {
    act("group.member", d().put("groupId", group).put("name", "Me").put("isMe", true));
    act("group.member", d().put("groupId", group).put("name", "Partner").put("isMe", false));
    for (var member : store.load().path("group").path("members")) {
      var n =
          d().put("memberId", member.path("id").asText()).put("start", "09:00").put("end", "12:00");
      n.putArray("days").add(1);
      act("group.availability", n);
    }
  }

  ObjectNode meeting(String group, String start) {
    return d().put("groupId", group)
        .put("topic", "Review derivatives")
        .put("date", "2026-11-30")
        .put("start", start)
        .put("minutes", 60);
  }

  void exam() throws Exception {
    long id = store.exams.save(new Exam("Calculus", LocalDate.of(2026, 12, 4), clock));
    store.topics.save(new Topic(id, "Derivatives", 2, 180));
  }

  @Test
  public void allToolsCanLoadEmptySharedDatabase() throws Exception {
    var r = store.response();
    assertEquals(0, r.path("state").path("grade").path("courses").size());
    assertEquals(0, r.path("calendar").size());
    assertFalse(r.path("rescue").path("hasPlan").asBoolean());
    assertTrue(r.path("version").isTextual());
  }

  @Test
  public void gradeUsesPartnerMathAndNeverWritesWhatIfAsActual() throws Exception {
    String c = course();
    assessment(c, "Coursework", 70, 80.0);
    String finalId = assessment(c, "Final", 30, null);
    var p = d().put("courseId", c).put("solveForId", finalId).put("target", 85);
    p.putObject("predictions");
    var r = store.gradePreview(p);
    assertEquals(80, r.path("current").path("averageOnGradedWork").asDouble(), .001);
    assertEquals(96.6667, r.path("requirement").path("requiredPercent").asDouble(), .001);
    p.put("name", "Aim for 85");
    act("grade.scenario", p);
    assertTrue(store.load().path("grade").path("assessments").get(1).path("actualGrade").isNull());
    assertEquals(1, store.load().path("grade").path("scenarios").size());
  }

  @Test
  public void invalidWeightsRollbackAllState() throws Exception {
    String c = course();
    assessment(c, "A", 70, 80.0);
    String before = store.load().toString();
    assertThrows(IllegalArgumentException.class, () -> assessment(c, "B", 40, null));
    assertEquals(before, store.load().toString());
  }

  @Test
  public void incompleteWeightsAndImpossibleTargetsAreExplicit() throws Exception {
    String c = course();
    String a = assessment(c, "Final", 50, null);
    var p = d().put("courseId", c).put("solveForId", a).put("target", 80);
    p.putObject("predictions");
    assertEquals(
        "INCOMPLETE_WEIGHTS", store.gradePreview(p).path("requirement").path("status").asText());
    assessment(c, "Other", 50, 0.0);
    assertEquals("IMPOSSIBLE", store.gradePreview(p).path("requirement").path("status").asText());
  }

  @Test
  public void gradeAssignmentLinkIsStableAndDoesNotDuplicateWork() throws Exception {
    String c = course(), a = assessment(c, "Report", 20, null);
    var n =
        d().put("assessmentId", a)
            .put("due", "2026-12-03T20:00")
            .put("minutes", 120)
            .put("importance", 3);
    assertTrue(act("grade.plan", n).path("location").asText().contains("grade_"));
    act("grade.plan", n);
    var workload = store.workload.load();
    assertEquals(1, workload.path("assignments").size());
    assertEquals(a, workload.path("assignments").get(0).path("sourceAssessmentId").asText());
    assertEquals(120, workload.path("assignments").get(0).path("estimate").asInt());
  }

  @Test
  public void mockTimerSurvivesPauseResumeAndRestart() throws Exception {
    String id = mock("");
    act("mock.start", d().put("id", id));
    clock.advance(125);
    String attempt = store.load().path("mock").path("attempts").get(0).path("id").asText();
    act("mock.pause", d().put("id", attempt).put("answered", 4));
    assertEquals(
        125, store.load().path("mock").path("attempts").get(0).path("savedElapsedSeconds").asInt());
    clock.advance(500);
    store = new SuiteStore(file, clock);
    assertEquals(
        "PAUSED",
        store
            .response()
            .path("state")
            .path("mock")
            .path("attempts")
            .get(0)
            .path("status")
            .asText());
    act("mock.resume", d().put("id", attempt));
    clock.advance(60);
    act("mock.finish", d().put("id", attempt).put("answered", 7));
    var a = store.load().path("mock").path("attempts").get(0);
    assertEquals(185, a.path("savedElapsedSeconds").asInt());
    assertEquals(7, a.path("answered").asInt());
    act("mock.score", d().put("id", attempt).put("answered", 7).put("correct", 6));
    assertEquals(6, store.load().path("mock").path("attempts").get(0).path("correct").asInt());
  }

  @Test
  public void closedPageTimerExpiresAtActualDeadline() throws Exception {
    String id = mock("");
    act("mock.start", d().put("id", id));
    clock.advance(4000);
    var r = new SuiteStore(file, clock).response();
    var a = r.path("state").path("mock").path("attempts").get(0);
    assertEquals("TIME_UP", a.path("status").asText());
    assertEquals("2026-11-30T09:00:00Z", a.path("finishedAt").asText());
  }

  @Test
  public void onlyOneMockCanRunAndBadScoresLeaveStateIntact() throws Exception {
    String first = mock(""), second = mock("");
    act("mock.start", d().put("id", first));
    assertThrows(IllegalStateException.class, () -> act("mock.start", d().put("id", second)));
    String id = store.load().path("mock").path("attempts").get(0).path("id").asText();
    assertThrows(IllegalArgumentException.class, () -> act("mock.hide", d().put("id", id)));
    act("mock.finish", d().put("id", id));
    String before = store.load().toString();
    assertThrows(
        IllegalArgumentException.class,
        () -> act("mock.score", d().put("id", id).put("answered", 2).put("correct", 3)));
    assertEquals(before, store.load().toString());
  }

  @Test
  public void archivingMockHistoryDoesNotDeleteAttempts() throws Exception {
    String id = mock("");
    act("mock.start", d().put("id", id));
    String a = store.load().path("mock").path("attempts").get(0).path("id").asText();
    act("mock.finish", d().put("id", a));
    act("mock.hide", d().put("id", a));
    assertEquals(1, store.load().path("mock").path("attempts").size());
    act("mock.restoreHistory", d());
    assertEquals(0, store.load().path("hiddenAttempts").size());
  }

  @Test
  public void archivingPracticeReleasesTimeAndKeepsResultsOnRestart() throws Exception {
    String id = mock("2026-11-30T09:00");
    act("mock.start", d().put("id", id));
    assertThrows(IllegalArgumentException.class, () -> act("mock.archive", d().put("id", id)));
    String attempt = store.load().path("mock").path("attempts").get(0).path("id").asText();
    act("mock.finish", d().put("id", attempt));
    act("mock.score", d().put("id", attempt).put("answered", 10).put("correct", 8));
    act("mock.archive", d().put("id", id));
    store = new SuiteStore(file, clock);
    assertFalse(
        store.load().path("mock").path("exams").get(0).path("hasScheduledTime").asBoolean());
    assertEquals(8, store.load().path("mock").path("attempts").get(0).path("correct").asInt());
    assertEquals(0, store.response().path("calendar").size());
    assertThrows(IllegalArgumentException.class, () -> act("mock.start", d().put("id", id)));
    act("mock.restoreExam", d().put("id", id));
    assertEquals(0, store.load().path("archivedMockExams").size());
    act("mock.start", d().put("id", id));
    assertEquals(2, store.load().path("mock").path("attempts").size());
  }

  @Test
  public void groupSearchUsesMembersAndSkipsScheduledMock() throws Exception {
    String group = group("Calculus friends");
    members(group);
    mock("2026-11-30T09:00");
    var search =
        d().put("groupId", group)
            .put("from", "2026-11-30")
            .put("to", "2026-11-30")
            .put("minutes", 60);
    var r = store.groupFind(search);
    assertEquals("10:00", r.path("options").get(0).path("start").asText());
    assertThrows(IllegalArgumentException.class, () -> act("group.book", meeting(group, "09:00")));
    act("group.book", meeting(group, "10:00"));
    assertEquals(1, store.load().path("group").path("sessions").size());
  }

  @Test
  public void sharedMemberIdPreventsDoubleBookingAcrossGroups() throws Exception {
    String first = group("First"), second = group("Second");
    members(first);
    act("group.member", d().put("groupId", second).put("name", "Me"));
    act("group.member", d().put("groupId", second).put("name", "Partner"));
    assertEquals(2, store.load().path("group").path("members").size());
    act("group.book", meeting(first, "09:00"));
    assertThrows(IllegalArgumentException.class, () -> act("group.book", meeting(second, "09:00")));
  }

  @Test
  public void cancelledMeetingReleasesCalendarButKeepsHistory() throws Exception {
    String id = group("Friends");
    members(id);
    act("group.book", meeting(id, "09:00"));
    var a = store.load().path("group").path("sessions").get(0);
    assertTrue(store.response().path("calendar").toString().contains("Group study"));
    act("group.cancel", d().put("id", a.path("id").asText()));
    assertEquals(
        "CANCELLED", store.load().path("group").path("sessions").get(0).path("status").asText());
    assertFalse(store.response().path("calendar").toString().contains("Group study"));
  }

  @Test
  public void groupAndMockBlockBothIndividualPlanners() throws Exception {
    String group = group("Friends");
    members(group);
    mock("2026-11-30T09:00");
    act("group.book", meeting(group, "10:00"));
    exam();
    store.availability.saveWindow(
        new AvailabilitySlot(LocalDate.of(2026, 11, 30), LocalTime.of(9, 0), LocalTime.of(12, 0)),
        180);
    var plan =
        new PlanningService(store.exams, store.topics, store.availability, store.plans, clock)
            .generate();
    assertEquals(1, plan.sessions().size());
    assertEquals(LocalDateTime.parse("2026-11-30T11:00"), plan.sessions().get(0).session().start());
    var routine =
        d().put("start", "09:00").put("end", "12:00").put("minutes", 180).put("blockMinutes", 60);
    routine.putArray("days").add(1);
    var req = d().put("revision", 0).put("action", "routine");
    req.set("data", routine);
    store.workload.action(req);
    var assignment =
        d().put("id", "")
            .put("title", "Report")
            .put("course", "Calculus")
            .put("due", "2026-11-30T12:00")
            .put("estimate", 60)
            .put("importance", 2)
            .put("notes", "");
    req = d().put("revision", 1).put("action", "saveAssignment");
    req.set("data", assignment);
    store.workload.action(req);
    assertEquals(0, store.workload.response().path("plan").path("scheduledMinutes").asInt());
  }

  @Test
  public void staleCrossFeatureRequestCannotOverwriteAnything() throws Exception {
    String c = course();
    var request = d().put("version", store.version(store.load())).put("action", "grade.course");
    request.set("data", d().put("name", "Physics"));
    store.exams.save(new Exam("New exam", LocalDate.of(2026, 12, 4), clock));
    assertThrows(IllegalArgumentException.class, () -> store.action(request));
    assertEquals(1, store.load().path("grade").path("courses").size());
  }

  void initialRescuePlan() throws Exception {
    exam();
    store.availability.saveWindow(
        new AvailabilitySlot(LocalDate.of(2026, 11, 30), LocalTime.of(9, 0), LocalTime.of(10, 0)),
        120);
    store.availability.saveWindow(
        new AvailabilitySlot(LocalDate.of(2026, 11, 30), LocalTime.of(11, 0), LocalTime.of(12, 0)),
        120);
    store.availability.saveWindow(
        new AvailabilitySlot(LocalDate.of(2026, 12, 1), LocalTime.of(9, 0), LocalTime.of(12, 0)),
        180);
    new PlanningService(store.exams, store.topics, store.availability, store.plans, clock)
        .generate();
    clock.advance(5 * 3600);
  }

  ObjectNode rescueData(String missed) throws Exception {
    return d().put("version", store.rescue.version())
        .put("week", "2026-11-30")
        .put("minutes", 30)
        .put("missedId", missed);
  }

  @Test
  public void selectedRescueKeepsIdsLinksHistoryAndOtherPlansAcrossRestart() throws Exception {
    initialRescuePlan();
    var before = store.plans.read().orElseThrow().sessions();
    new PlanningService(store.exams, store.topics, store.availability, store.plans, clock)
        .complete(before.get(0).id());
    store.rescue.status(
        d().put("version", store.rescue.version())
            .put("id", before.get(1).id())
            .put("status", "MISSED"));
    String missed = String.valueOf(before.get(1).id());
    var preview = store.rescue.preview(rescueData(missed));
    assertEquals(60, preview.path("scheduled").asInt());
    store.rescue.save(rescueData(missed));
    var first = store.rescue.overview();
    assertEquals(5, first.path("sessions").size());
    assertTrue(first.path("sessions").toString().contains("sourceMissedId"));
    assertTrue(
        store.plans.read().orElseThrow().sessions().stream()
            .anyMatch(s -> s.id() == before.get(2).id()));
    Set<Long> ids = new HashSet<>();
    store.plans.read().orElseThrow().sessions().forEach(s -> ids.add(s.id()));
    store.rescue.save(rescueData(missed));
    Set<Long> again = new HashSet<>();
    store.plans.read().orElseThrow().sessions().forEach(s -> again.add(s.id()));
    assertEquals(ids, again);
    store = new SuiteStore(file, clock);
    assertEquals(5, store.rescue.overview().path("sessions").size());
    assertEquals(
        60,
        store.plans.read().orElseThrow().sessions().stream()
            .filter(s -> s.status() == PlanRepository.Status.COMPLETED)
            .mapToInt(s -> s.session().minutes())
            .sum());
  }

  @Test
  public void normalRebuildDoesNotEraseMissedHistory() throws Exception {
    initialRescuePlan();
    var sessions = store.plans.read().orElseThrow().sessions();
    for (int i = 0; i < 2; i++)
      store.rescue.status(
          d().put("version", store.rescue.version())
              .put("id", sessions.get(i).id())
              .put("status", "MISSED"));
    new PlanningService(store.exams, store.topics, store.availability, store.plans, clock)
        .generate();
    assertEquals(
        2,
        store.plans.read().orElseThrow().sessions().stream()
            .filter(s -> s.status() == PlanRepository.Status.MISSED)
            .count());
  }

  @Test
  public void rescueRequiresExplicitStatusAndCannotMarkFutureMissed() throws Exception {
    initialRescuePlan();
    assertThrows(IllegalArgumentException.class, () -> store.rescue.preview(rescueData("")));
    var future = store.plans.read().orElseThrow().sessions().get(2);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            store.rescue.status(
                d().put("version", store.rescue.version())
                    .put("id", future.id())
                    .put("status", "MISSED")));
  }

  @Test
  public void allWebPagesUseSameNavigationAndProtectPosts() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var handler = new SuitePage(store);
    for (String route :
        List.of("/home", "/grades", "/groups", "/mock-exams", "/rescue", "/suite", "/assets"))
      server.createContext(route, handler);
    server.start();
    try {
      var client = HttpClient.newHttpClient();
      String base = "http://127.0.0.1:" + server.getAddress().getPort();
      for (String path : List.of("/home", "/grades", "/groups", "/mock-exams", "/rescue")) {
        var r =
            client.send(
                HttpRequest.newBuilder(URI.create(base + path)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("data-unified-shell"));
        assertTrue(r.body().contains("Assignment workload"));
      }
      var r =
          client.send(
              HttpRequest.newBuilder(URI.create(base + "/suite/state")).build(),
              HttpResponse.BodyHandlers.ofString());
      assertEquals(200, r.statusCode());
      var bad =
          HttpRequest.newBuilder(URI.create(base + "/suite/action"))
              .header("Content-Type", "application/json")
              .header("Origin", "http://other.example")
              .POST(HttpRequest.BodyPublishers.ofString("{}"))
              .build();
      assertEquals(403, client.send(bad, HttpResponse.BodyHandlers.ofString()).statusCode());
    } finally {
      server.stop(0);
    }
  }

  @Test
  public void runningTimerSecondsCannotBreakMinuteBasedStudyWindows() throws Exception {
    clock.advance(17);
    String id = mock("");
    act("mock.start", d().put("id", id));
    exam();
    store.availability.saveWindow(
        new AvailabilitySlot(LocalDate.of(2026, 11, 30), LocalTime.of(8, 0), LocalTime.of(12, 0)),
        240);
    var p =
        new PlanningService(store.exams, store.topics, store.availability, store.plans, clock)
            .generate();
    assertEquals(LocalDateTime.parse("2026-11-30T09:01"), p.sessions().get(0).session().start());
    assertTrue(p.sessions().stream().allMatch(s -> s.session().start().getSecond() == 0));
  }

  @Test
  public void editingACourseTimetableMarksExistingExamPlanOutOfDate() throws Exception {
    exam();
    store.availability.saveWindow(
        new AvailabilitySlot(LocalDate.of(2026, 11, 30), LocalTime.of(9, 0), LocalTime.of(12, 0)),
        180);
    new PlanningService(store.exams, store.topics, store.availability, store.plans, clock)
        .generate();
    var courses = new CourseScheduleStore(file);
    var state = courses.load();
    state.put("calendarConfirmed", true);
    courses.save(state);
    assertTrue(store.plans.read().orElseThrow().stale());
  }

  @Test
  public void plannedMockLinkedToAnExamMustBeBeforeItsDay() throws Exception {
    exam();
    long id = store.exams.findAll().get(0).id();
    var data =
        d().put("course", "Calculus")
            .put("title", "Practice")
            .put("scheduledFor", "2026-12-04T10:00")
            .put("duration", 60)
            .put("questions", 20)
            .put("target", 80)
            .put("examId", id);
    assertThrows(IllegalArgumentException.class, () -> act("mock.save", data));
    assertEquals(0, store.load().path("mock").path("exams").size());
    String practice = mock("2026-12-04T10:00");
    data.put("id", practice);
    assertThrows(IllegalArgumentException.class, () -> act("mock.save", data));
    assertFalse(store.load().path("examLinks").has(practice));
  }
}
