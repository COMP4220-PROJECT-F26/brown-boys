package com.studyplanner;

import static org.junit.Assert.*;

import com.fasterxml.jackson.databind.node.*;
import com.sun.net.httpserver.*;
import java.net.*;
import java.net.http.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class CourseScheduleTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();

  ObjectNode state() throws Exception {
    var s = new CourseScheduleStore(temp.newFile().toPath()).load();
    s.put("calendarConfirmed", true);
    s.put("startDate", "2027-01-04");
    s.put("endDate", "2027-04-30");
    return s;
  }

  ObjectNode course(ObjectNode s, String code, String id, String start, String end) {
    var c = ((ArrayNode) s.path("courses")).addObject();
    c.put("code", code);
    c.put("name", code);
    c.put("checked", true);
    var o = c.putArray("options").addObject();
    o.put("id", id);
    o.put("name", id);
    o.put("asynchronous", false);
    var m = o.putArray("meetings").addObject();
    m.put("day", 1);
    m.put("start", start);
    m.put("end", end);
    m.put("location", "Room A");
    return c;
  }

  @Test
  public void overlapRejectedAndAlternativeFound() throws Exception {
    var s = state();
    course(s, "COMP-1400", "A", "09:00", "10:00");
    var b = course(s, "COMP-1410", "B", "09:30", "10:30");
    var alt = (ObjectNode) b.path("options").get(0).deepCopy();
    alt.put("id", "C");
    ((ObjectNode) alt.path("meetings").get(0)).put("start", "11:00").put("end", "12:00");
    ((ArrayNode) b.path("options")).add(alt);
    var r = CourseSchedule.solve(s);
    assertEquals(List.of(List.of("A", "C")), r.choices());
    assertFalse(r.conflicts().isEmpty());
  }

  @Test
  public void touchingMeetingsAreAllowed() throws Exception {
    var s = state();
    course(s, "COMP-1400", "A", "09:00", "10:00");
    course(s, "COMP-1410", "B", "10:00", "11:00");
    assertEquals(1, CourseSchedule.solve(s).choices().size());
  }

  @Test
  public void requiredLabIsIncludedInClashChecks() throws Exception {
    var s = state();
    var a = course(s, "COMP-1400", "A", "09:00", "10:00");
    var lab = ((ArrayNode) a.path("options").get(0).path("meetings")).addObject();
    lab.put("day", 2).put("start", "14:00").put("end", "16:00").put("location", "Lab");
    var b = course(s, "COMP-1410", "B", "15:00", "16:00");
    ((ObjectNode) b.path("options").get(0).path("meetings").get(0)).put("day", 2);
    assertTrue(CourseSchedule.solve(s).choices().isEmpty());
  }

  @Test
  public void impossibleScheduleDoesNotCreatePartialChoice() throws Exception {
    var s = state();
    course(s, "COMP-1400", "A", "09:00", "11:00");
    course(s, "COMP-1410", "B", "10:00", "11:00");
    assertTrue(CourseSchedule.solve(s).choices().isEmpty());
  }

  @Test
  public void duplicateCourseAndRepeatedOptionIdRejected() throws Exception {
    var s = state();
    course(s, "COMP-1400", "A", "09:00", "10:00");
    course(s, "COMP-1400", "B", "11:00", "12:00");
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
    ((ObjectNode) s.path("courses").get(1)).put("code", "COMP-1410");
    ((ObjectNode) s.path("courses").get(1).path("options").get(0)).put("id", "A");
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
  }

  @Test
  public void emptyReversedAndSecondsRejected() throws Exception {
    var s = state();
    var c = course(s, "COMP-1400", "A", "10:00", "09:00");
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
    var m = (ObjectNode) c.path("options").get(0).path("meetings").get(0);
    m.put("start", "09:00:30").put("end", "11:00");
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
    m.put("start", "09:00");
    ((ArrayNode) c.path("options").get(0).path("meetings")).removeAll();
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
  }

  @Test
  public void asynchronousOptionsNeedExplicitConfirmation() throws Exception {
    var s = state();
    var c = course(s, "COMP-1400", "A", "09:00", "10:00");
    var o = (ObjectNode) c.path("options").get(0);
    o.put("asynchronous", true);
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
    ((ArrayNode) o.path("meetings")).removeAll();
    assertEquals(1, CourseSchedule.solve(s).choices().size());
  }

  @Test
  public void completedAndInProgressCannotOverlap() throws Exception {
    var s = state();
    ((ArrayNode) s.path("completed")).add("COMP-1400");
    ((ArrayNode) s.path("inProgress")).add("COMP-1400");
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
  }

  @Test
  public void prerequisitesAndCalendarMustBeReviewedBeforeComparison() throws Exception {
    var s = state();
    var c = course(s, "COMP-1400", "A", "09:00", "10:00");
    c.put("checked", false);
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.solve(s));
    c.put("checked", true);
    s.put("calendarConfirmed", false);
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.solve(s));
  }

  @Test
  public void resultLimitIsHonestAndBounded() throws Exception {
    var s = state();
    for (int i = 0; i < 3; i++) {
      var c = course(s, "COMP-" + (1400 + i), "A" + i, "09:00", "10:00");
      var base = (ObjectNode) c.path("options").get(0);
      base.put("asynchronous", true);
      ((ArrayNode) base.path("meetings")).removeAll();
      for (int j = 1; j < 5; j++) {
        var copy = base.deepCopy();
        copy.put("id", "A" + i + "_" + j);
        ((ArrayNode) c.path("options")).add(copy);
      }
    }
    var r = CourseSchedule.solve(s);
    assertEquals(50, r.choices().size());
    assertTrue(r.limited());
    assertTrue(r.explored() < 100000);
  }

  @Test
  public void staleSaveDoesNotOverwriteNewerPlan() throws Exception {
    var store = new CourseScheduleStore(temp.newFile().toPath());
    var a = store.load();
    var b = a.deepCopy();
    store.save(a);
    b.put("term", "Stale");
    assertThrows(IllegalArgumentException.class, () -> store.save(b));
    assertNotEquals("Stale", store.load().path("term").asText());
  }

  @Test
  public void selectionPersistsAndRejectsTamperedClash() throws Exception {
    var store = new CourseScheduleStore(temp.newFile().toPath());
    var s = state();
    course(s, "COMP-1400", "A", "09:00", "10:00");
    course(s, "COMP-1410", "B", "10:00", "11:00");
    ((ArrayNode) s.path("selected")).add("A").add("B");
    store.save(s);
    assertEquals(s.path("selected"), store.load().path("selected"));
    var m = (ObjectNode) s.path("courses").get(1).path("options").get(0).path("meetings").get(0);
    m.put("start", "09:30");
    assertThrows(IllegalArgumentException.class, () -> store.save(s));
    assertEquals("10:00", store.load().at("/courses/1/options/0/meetings/0/start").asText());
  }

  @Test
  public void meetingsOutsideShortDateRangeDoNotCreateFalseClashes() throws Exception {
    var s = state();
    s.put("startDate", "2027-01-05");
    s.put("endDate", "2027-01-05");
    course(s, "COMP-1400", "A", "09:00", "10:00");
    course(s, "COMP-1410", "B", "09:00", "10:00");
    assertEquals(1, CourseSchedule.solve(s).choices().size());
  }

  @Test
  public void apiRejectsCrossSitePostsAndPersistsLocalState() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/schedule", new CourseSchedulePage(new CourseScheduleStore(temp.newFile().toPath())));
    server.start();
    try {
      var client = HttpClient.newHttpClient();
      var base = "http://127.0.0.1:" + server.getAddress().getPort();
      var post =
          HttpRequest.newBuilder(URI.create(base + "/schedule/state"))
              .header("Origin", "https://other.example")
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString(state().toString()))
              .build();
      assertEquals(403, client.send(post, HttpResponse.BodyHandlers.ofString()).statusCode());
      var get = HttpRequest.newBuilder(URI.create(base + "/schedule/state")).build();
      assertEquals(200, client.send(get, HttpResponse.BodyHandlers.ofString()).statusCode());
      assertEquals(
          404,
          client
              .send(
                  HttpRequest.newBuilder(URI.create(base + "/schedule/unknown")).build(),
                  HttpResponse.BodyHandlers.ofString())
              .statusCode());
    } finally {
      server.stop(0);
    }
  }

  @Test
  public void catalogKeepsAppliedComputingDistinctFromOtherDegrees() throws Exception {
    try (var in = getClass().getResourceAsStream("/static/schedule-catalog.json")) {
      var c = AssignmentReview.JSON.readTree(in);
      assertEquals(19, c.path("required").size());
      assertEquals(24, c.path("courses").size());
      assertEquals(576, c.path("requirementsPage").asInt());
      assertTrue(c.path("required").toString().contains("COMP-4220"));
      assertFalse(c.path("required").toString().contains("COMP-4540"));
    }
  }

  @Test
  public void bundledCalendarEndpointReturnsTheOriginalPdf() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/schedule", new CourseSchedulePage(new CourseScheduleStore(temp.newFile().toPath())));
    server.start();
    try {
      var client = HttpClient.newHttpClient();
      var uri =
          URI.create(
              "http://127.0.0.1:" + server.getAddress().getPort() + "/schedule/calendar.pdf");
      var response =
          client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofByteArray());
      assertEquals(200, response.statusCode());
      assertEquals("application/pdf", response.headers().firstValue("Content-Type").orElse(""));
      try (var source = getClass().getResourceAsStream("/static/schedule-calendar.pdf")) {
        assertArrayEquals(source.readAllBytes(), response.body());
      }
      assertTrue(
          new String(response.body(), 0, 5, java.nio.charset.StandardCharsets.US_ASCII)
              .startsWith("%PDF-"));
    } finally {
      server.stop(0);
    }
  }

  @Test
  public void clashMessageNamesBothCoursesOptionsAndExactOverlap() throws Exception {
    var s = state();
    course(s, "COMP-1400", "Lecture01", "09:00", "10:00");
    course(s, "COMP-1410", "Lecture02", "09:30", "11:00");
    var message = CourseSchedule.solve(s).conflicts().getFirst();
    assertTrue(message.contains("COMP-1400 / Lecture01"));
    assertTrue(message.contains("COMP-1410 / Lecture02"));
    assertTrue(message.contains("MONDAY"));
    assertTrue(message.contains("Overlap: 09:30–10:00"));
  }

  @Test
  public void electiveCreditsCannotBeDoubleCountedOrUseCoreCourses() throws Exception {
    var s = state();
    var assignments = s.putArray("electiveAssignments");
    assignments.addObject().put("code", "PSYC-1150").put("bucket", "social").put("reviewed", true);
    assignments.addObject().put("code", "PSYC-1150").put("bucket", "free").put("reviewed", true);
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
    assignments
        .removeAll()
        .addObject()
        .put("code", "COMP-1400")
        .put("bucket", "comp")
        .put("reviewed", true);
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
  }

  @Test
  public void excludedCompElectiveAndUnreviewedCategoryAreRejected() throws Exception {
    var s = state();
    var a = s.putArray("electiveAssignments").addObject();
    a.put("code", "COMP-2057").put("bucket", "comp").put("reviewed", true);
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
    a.put("code", "COMP-3710").put("reviewed", false);
    assertThrows(IllegalArgumentException.class, () -> CourseSchedule.validate(s));
    a.put("reviewed", true);
    CourseSchedule.validate(s);
  }

  @Test
  public void electiveAssignmentsSurviveReloadAndDoNotRequireOldCreditToStayCompleted()
      throws Exception {
    var store = new CourseScheduleStore(temp.newFile().toPath());
    var s = store.load();
    s.putArray("completed").add("PSYC-1150");
    s.putArray("electiveAssignments")
        .addObject()
        .put("code", "PSYC-1150")
        .put("bucket", "social")
        .put("reviewed", true);
    store.save(s);
    ((ArrayNode) s.path("completed")).removeAll();
    store.save(s);
    assertEquals("PSYC-1150", store.load().at("/electiveAssignments/0/code").asText());
  }
}
