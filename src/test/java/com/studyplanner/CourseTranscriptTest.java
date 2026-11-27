package com.studyplanner;

import static org.junit.Assert.*;

import java.time.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.junit.Test;

public class CourseTranscriptTest {
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

  private CourseTranscript.Preview parse(String s) {
    return CourseTranscript.parsePages(List.of(s), TODAY);
  }

  @Test
  public void earnedCreditCurrentAndFutureAreSeparated() {
    var p =
        parse(
            "F2025\n"
                + "COMP 1400 Programming 3.000 3.000 65\n"
                + "F2026\n"
                + "COMP 4220 Agile 3.000 0.000\n"
                + "W2027\n"
                + "COMP 3400 Design 3.000 0.000\n");
    assertEquals(
        List.of("completed", "inProgress", "review"),
        p.items().stream().map(CourseTranscript.Item::status).toList());
  }

  @Test
  public void failuresAndWithdrawalsNeverBecomeCompleted() {
    var p =
        parse("F2026\nMATH 1020 Foundations 3.000 0.000 28\nCOMP 4670 Security 3.000 0.000 W\n");
    assertTrue(p.items().stream().allMatch(i -> i.status().equals("notCompleted")));
  }

  @Test
  public void repeatedAttemptsAreGroupedAndPastCreditKept() {
    var p =
        parse(
            "F2024\n"
                + "COMP 1400 Programming 3.000 0.000 20\n"
                + "W2025\n"
                + "COMP 1400 Programming 3.000 3.000 70\n"
                + "F2026\n"
                + "COMP 1400 Programming 3.000 0.000\n");
    assertEquals(1, p.items().size());
    assertEquals("completed", p.items().getFirst().status());
    assertTrue(p.items().getFirst().reason().contains("combined attempts"));
  }

  @Test
  public void projectPartAloneCannotCompleteCourseButFinalSixCreditsCan() {
    assertEquals(
        "review", parse("F2026\nCOMP 4990 Project 3.000 3.000 77\n").items().getFirst().status());
    assertEquals(
        "review", parse("F2026\nCOMP 4990Z Project 6.000 6.000 77\n").items().getFirst().status());
    var a = parse("F2026\nCOMP 4990A Project 0.000 0.000 IP\n");
    assertEquals("review", a.items().getFirst().status());
    var b =
        parse(
            "F2025\nCOMP 4990A Project 0.000 0.000 IP\nW2026\nCOMP 4990B Project 6.000 6.000 77\n");
    assertEquals("COMP-4990", b.items().getFirst().code());
    assertEquals("completed", b.items().getFirst().status());
  }

  @Test
  public void otherSuffixesNeedManualReview() {
    assertEquals(
        "review",
        parse("F2026\nCOMP 1400A Programming 3.000 3.000 65\n").items().getFirst().status());
  }

  @Test
  public void unknownAndOldBlankGradesAreNotAssumedInProgress() {
    var p =
        parse("COMP 1400 Programming 3.000 0.000\nW2020\nCOMP 1410 Programming II 3.000 0.000\n");
    assertTrue(p.items().stream().allMatch(i -> i.status().equals("review")));
  }

  @Test
  public void unrecognizedRowsAreReportedAndEmptyScansRejected() {
    assertThrows(IllegalArgumentException.class, () -> parse("No course data"));
    var p = parse("F2026\nCOMP 1400 Programming 3.000 3.000 65\nCOMP 1410 broken row\n");
    assertTrue(p.note().contains("could not be read"));
  }

  @Test
  public void identifyingHeadersNeverEnterPreview() {
    var p =
        parse(
            "Student name: PRIVATE_PERSON\n"
                + "Student ID: PRIVATE_NUMBER\n"
                + "F2026\n"
                + "COMP 1400 Programming 3.000 3.000 65\n");
    assertFalse(p.toString().contains("PRIVATE"));
  }

  @Test
  public void realPdfExtractionUsesSortedRowsAndDoesNotSaveSource() throws Exception {
    byte[] bytes;
    try (var doc = new PDDocument()) {
      var page = new PDPage();
      doc.addPage(page);
      try (var text = new PDPageContentStream(doc, page)) {
        text.beginText();
        text.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        text.newLineAtOffset(30, 700);
        text.showText("F2026");
        text.newLineAtOffset(0, -20);
        text.showText("COMP 1400 Programming 3.000 3.000 65");
        text.endText();
      }
      var out = new java.io.ByteArrayOutputStream();
      doc.save(out);
      bytes = out.toByteArray();
    }
    var p = CourseTranscript.read(bytes, TODAY);
    assertEquals("completed", p.items().getFirst().status());
    assertEquals(1, p.items().getFirst().pages().getFirst().intValue());
  }

  @Test
  public void extraCourseNamesSurviveSaving() throws Exception {
    var file = java.nio.file.Files.createTempFile("schedule-", ".db");
    try {
      var store = new CourseScheduleStore(file);
      var state = store.load();
      state
          .putArray("extraCourses")
          .addObject()
          .put("code", "COMP-4670")
          .put("name", "Network Security");
      store.save(state);
      assertEquals("Network Security", store.load().at("/extraCourses/0/name").asText());
    } finally {
      java.nio.file.Files.deleteIfExists(file);
    }
  }

  @Test
  public void multipartPreviewEndpointDoesNotSaveCategories() throws Exception {
    byte[] pdf;
    try (var doc = new PDDocument()) {
      var page = new PDPage();
      doc.addPage(page);
      try (var text = new PDPageContentStream(doc, page)) {
        text.beginText();
        text.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        text.newLineAtOffset(30, 700);
        text.showText("F2026");
        text.newLineAtOffset(0, -20);
        text.showText("COMP 1400 Programming 3.000 3.000 65");
        text.endText();
      }
      var out = new java.io.ByteArrayOutputStream();
      doc.save(out);
      pdf = out.toByteArray();
    }
    var dir = java.nio.file.Files.createTempDirectory("transcript-route-");
    var store = new CourseScheduleStore(dir.resolve("test.db"));
    var server =
        com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/schedule", new CourseSchedulePage(store));
    server.start();
    try {
      var body = new java.io.ByteArrayOutputStream();
      body.write(
          "--TESTBOUNDARY\r\nContent-Disposition: form-data; name=\"file\"; filename=\"transcript.pdf\"\r\nContent-Type: application/pdf\r\n\r\n"
              .getBytes());
      body.write(pdf);
      body.write("\r\n--TESTBOUNDARY--\r\n".getBytes());
      var request =
          java.net.http.HttpRequest.newBuilder(
                  java.net.URI.create(
                      "http://127.0.0.1:" + server.getAddress().getPort() + "/schedule/transcript"))
              .header("Content-Type", "multipart/form-data; boundary=TESTBOUNDARY")
              .POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
              .build();
      var response =
          java.net.http.HttpClient.newHttpClient()
              .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
      assertEquals(200, response.statusCode());
      assertEquals(
          "completed",
          AssignmentReview.JSON.readTree(response.body()).at("/items/0/status").asText());
      assertEquals(0, store.load().path("completed").size());
      assertEquals(0, store.load().path("revision").asInt());
    } finally {
      server.stop(0);
      try (var paths = java.nio.file.Files.walk(dir)) {
        for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList())
          java.nio.file.Files.delete(path);
      }
    }
  }
}
