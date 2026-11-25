package com.studyplanner;

import static org.junit.Assert.*;

import com.sun.net.httpserver.*;
import java.io.*;
import java.math.BigDecimal;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import javax.imageio.ImageIO;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class VisionPdfTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  MistakeStore store;
  long id;

  static String reading(String text, String diagram, String uncertain) throws Exception {
    return AssignmentReview.JSON.writeValueAsString(
        Map.of("page_text", text, "diagram_notes", diagram, "uncertainties", uncertain));
  }

  @Before
  public void setup() throws Exception {
    store = new MistakeStore(temporary.getRoot().toPath().resolve("vision.db"));
    id =
        store.save(
            0,
            "Addition",
            "PDF instructions",
            "Q1 worth 2 marks.",
            "Q1: 5",
            new BigDecimal("2"),
            MistakeTrackerTest.NOW);
  }

  VisionDocuments.Document attach(int pages, String role) throws Exception {
    var doc =
        store
            .documents()
            .importPdf("diagram.pdf", AssignmentFilesTest.pdf(true, pages), MistakeTrackerTest.NOW);
    var a = store.find(id).orElseThrow();
    store.save(
        id,
        a.title(),
        a.instructions(),
        a.rubric(),
        a.answers(),
        a.maxMarks(),
        MistakeTrackerTest.NOW,
        Map.of(role, doc.token()));
    return doc;
  }

  @Test
  public void preservesEveryPageAsReadableJpegAndPersistsAcrossRestart() throws Exception {
    var doc = attach(2, "instructions");
    var pages = store.documents().pages(id);
    assertEquals(2, pages.size());
    for (var page : pages) {
      var image = ImageIO.read(new ByteArrayInputStream(page.jpeg()));
      assertNotNull(image);
      assertEquals(2000, Math.max(image.getWidth(), image.getHeight()));
      assertEquals("", page.reading());
    }
    assertEquals(
        2,
        new MistakeStore(temporary.getRoot().toPath().resolve("vision.db"))
            .documents()
            .bindings(id)
            .get("instructions")
            .pages());
    assertArrayEquals(pages.getFirst().jpeg(), store.documents().image(doc.token(), 1));
  }

  @Test
  public void acceptsImageOnlyAndBlankPagesInsteadOfSkippingThem() throws Exception {
    var doc =
        store
            .documents()
            .importPdf("scan.pdf", AssignmentFilesTest.pdf(false, 2), MistakeTrackerTest.NOW);
    assertEquals(2, doc.pages());
  }

  @Test
  public void rejectsOversizedBrokenOrTooManyPagesWithoutPartialDocument() throws Exception {
    assertThrows(
        IllegalArgumentException.class,
        () -> store.documents().importPdf("bad.pdf", new byte[0], MistakeTrackerTest.NOW));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            store
                .documents()
                .importPdf(
                    "bad.pdf", new byte[AssignmentFiles.MAX_BYTES + 1], MistakeTrackerTest.NOW));
    assertThrows(
        IllegalArgumentException.class,
        () -> store.documents().importPdf("bad.pdf", "not PDF".getBytes(), MistakeTrackerTest.NOW));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            store
                .documents()
                .importPdf("bad.pdf", AssignmentFilesTest.pdf(true, 11), MistakeTrackerTest.NOW));
  }

  @Test
  public void staleDocumentTokenRollsBackOtherEdits() throws Exception {
    var a = store.find(id).orElseThrow();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            store.save(
                id,
                "Lost title",
                a.instructions(),
                a.rubric(),
                a.answers(),
                a.maxMarks(),
                MistakeTrackerTest.NOW,
                Map.of("instructions", "00000000-0000-0000-0000-000000000000")));
    assertEquals("Addition", store.find(id).orElseThrow().title());
  }

  @Test
  public void totalPageLimitAndLockedAssignmentPreventAttachmentChange() throws Exception {
    var doc = attach(6, "instructions");
    var other =
        store
            .documents()
            .importPdf("answers.pdf", AssignmentFilesTest.pdf(true, 5), MistakeTrackerTest.NOW);
    var a = store.find(id).orElseThrow();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            store.save(
                id,
                a.title(),
                a.instructions(),
                a.rubric(),
                a.answers(),
                a.maxMarks(),
                MistakeTrackerTest.NOW,
                Map.of("answers", other.token())));
    assertEquals(1, store.documents().bindings(id).size());
    store.claim(id);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            store.save(
                id,
                a.title(),
                a.instructions(),
                a.rubric(),
                a.answers(),
                a.maxMarks(),
                MistakeTrackerTest.NOW,
                Map.of("instructions", "")));
    assertEquals(doc.token(), store.documents().bindings(id).get("instructions").token());
  }

  @Test
  public void allPageReadingsAndDiagramNotesEnterTheirCorrectSourceRole() throws Exception {
    attach(2, "instructions");
    attach(1, "answers");
    for (var p : store.documents().pages(id))
      store
          .documents()
          .saveReading(p, reading(p.role() + " page " + p.number(), "Graph: marked value 4.", ""));
    var a = store.find(id).orElseThrow();
    assertTrue(a.visualRequirements().contains("instructions page 2"));
    assertTrue(a.visualAnswers().contains("answers page 1"));
    assertFalse(a.visualAnswers().contains("instructions page 2"));
    assertFalse(a.visualUncertain());
  }

  @Test
  public void uncertainOrUnreadPagesWithholdOverallScore() throws Exception {
    attach(1, "instructions");
    assertFalse(
        AssignmentReview.parse(MistakeTrackerTest.feedback(), store.find(id).orElseThrow())
            .hasScore());
    store
        .documents()
        .saveReading(
            store.documents().pages(id).getFirst(),
            reading("Q1: Find 2 + 2.", "Graph present", "Endpoint label unreadable"));
    var a = store.find(id).orElseThrow();
    assertTrue(a.visualUncertain());
    assertFalse(AssignmentReview.parse(MistakeTrackerTest.feedback(), a).hasScore());
  }

  @Test
  public void quotesCanBeGroundedInPdfReadingButNotInventedText() throws Exception {
    attach(1, "instructions");
    store
        .documents()
        .saveReading(store.documents().pages(id).getFirst(), reading("Q1: Find 2 + 2.", "", ""));
    var a = store.find(id).orElseThrow();
    assertTrue(AssignmentReview.parse(MistakeTrackerTest.feedback(), a).hasScore());
    assertFalse(
        AssignmentReview.parse(
                MistakeTrackerTest.feedback().replace("Q1: Find 2 + 2.", "invented graph label"), a)
            .hasScore());
  }

  @Test
  public void savingPracticeKeepsPdfSnapshotAfterAssignmentPdfChanges() throws Exception {
    var doc = attach(1, "instructions");
    store
        .documents()
        .saveReading(store.documents().pages(id).getFirst(), reading("Q1: Find 2 + 2.", "", ""));
    store.claim(id);
    store.finish(id, MistakeTrackerTest.feedback(), "");
    var a = store.find(id).orElseThrow();
    store.saveMistakes(
        a, AssignmentReview.parse(a.feedback(), a), List.of(0), MistakeTrackerTest.NOW);
    store.save(
        id,
        a.title(),
        a.instructions(),
        a.rubric(),
        a.answers(),
        a.maxMarks(),
        MistakeTrackerTest.NOW,
        Map.of("instructions", ""));
    assertTrue(store.mistakes().getFirst().pdfSources().contains(doc.token()));
    assertNotNull(store.documents().image(doc.token(), 1));
    assertTrue(
        MistakeView.render(store, true, id, 4, "", Map.of())
            .contains("Original PDF pages for this practice item"));
  }

  @Test
  public void invalidPageReadingsAreNotCached() throws Exception {
    attach(1, "instructions");
    var p = store.documents().pages(id).getFirst();
    for (String bad :
        List.of(
            "bad", "{}", "{\"page_text\":\"\",\"diagram_notes\":\"\",\"uncertainties\":\"\"}")) {
      assertThrows(IllegalArgumentException.class, () -> store.documents().saveReading(p, bad));
    }
    assertEquals("", store.documents().pages(id).getFirst().reading());
  }

  @Test
  public void rejectsMalformedTokensAndMissingPage() throws Exception {
    assertThrows(
        IllegalArgumentException.class, () -> store.documents().image("../../etc/passwd", 1));
    var doc = attach(1, "instructions");
    assertThrows(IllegalArgumentException.class, () -> store.documents().image(doc.token(), 2));
  }

  @Test
  public void quotaResetDurationsAreBoundedAndReadable() {
    assertEquals(66000, GroqGrader.resetMillis("1m5s"));
    assertEquals(1750, GroqGrader.resetMillis("750ms"));
    assertEquals(65000, GroqGrader.resetMillis("broken"));
    assertEquals(300000, GroqGrader.resetMillis("24h"));
  }

  @Test
  public void sendsEveryPageOnceAndGradesOnlyAfterAllReadings() throws Exception {
    attach(2, "instructions");
    var vision = new AtomicInteger();
    var grade = new AtomicInteger();
    var seen = new ArrayList<byte[]>();
    var progress = new ArrayList<String>();
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/chat",
        e -> {
          try {
            var request = AssignmentReview.JSON.readTree(e.getRequestBody().readAllBytes());
            String content;
            if (request.path("model").asText().equals("qwen/qwen3.8-27b")) {
              vision.incrementAndGet();
              var blocks = request.at("/messages/1/content");
              assertEquals(2, blocks.size());
              String data = blocks.get(1).at("/image_url/url").asText();
              assertTrue(data.startsWith("data:image/jpeg;base64,"));
              seen.add(Base64.getDecoder().decode(data.substring(data.indexOf(',') + 1)));
              content =
                  reading("Q1: Find 2 + 2.", "Graph observed on full page " + vision.get(), "");
            } else {
              grade.incrementAndGet();
              assertEquals(2, vision.get());
              assertTrue(request.toString().contains("Graph observed on full page 2"));
              content = MistakeTrackerTest.feedback();
            }
            byte[] reply = GroqGradingTest.envelope(content, "stop").getBytes();
            e.getResponseHeaders().set("x-ratelimit-remaining-tokens", "100000");
            e.sendResponseHeaders(200, reply.length);
            e.getResponseBody().write(reply);
            e.close();
          } catch (Exception error) {
            throw new RuntimeException(error);
          }
        });
    server.start();
    try {
      var grader =
          new GroqGrader(
              HttpClient.newHttpClient(),
              URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"),
              () -> "test-key",
              GroqGrader.MODEL,
              store);
      grader.grade(store.find(id).orElseThrow(), progress::add);
      assertEquals(2, vision.get());
      assertEquals(1, grade.get());
      assertEquals(2, seen.size());
      assertTrue(progress.stream().anyMatch(m -> m.contains("page 2 of 2")));
      grader.grade(store.find(id).orElseThrow());
      assertEquals(2, vision.get());
      assertEquals(2, grade.get());
    } finally {
      server.stop(0);
    }
  }

  @Test
  public void interruptedQuotaJobResumesWithoutRereadingSuccessfulPage() throws Exception {
    attach(2, "instructions");
    var calls = new AtomicInteger();
    var fail = new AtomicBoolean(true);
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/chat",
        e -> {
          try {
            var request = AssignmentReview.JSON.readTree(e.getRequestBody().readAllBytes());
            boolean visual = request.path("model").asText().equals("qwen/qwen3.8-27b");
            int count = visual ? calls.incrementAndGet() : 0;
            int code = visual && count == 2 && fail.getAndSet(false) ? 429 : 200;
            String content =
                visual
                    ? reading("Q1: Find 2 + 2.", "Graph read", "")
                    : MistakeTrackerTest.feedback();
            byte[] response = GroqGradingTest.envelope(content, "stop").getBytes();
            e.getResponseHeaders().set("retry-after", "1");
            e.getResponseHeaders().set("x-ratelimit-remaining-tokens", "100000");
            e.sendResponseHeaders(code, response.length);
            e.getResponseBody().write(response);
            e.close();
          } catch (Exception error) {
            throw new RuntimeException(error);
          }
        });
    server.start();
    try {
      var grader =
          new GroqGrader(
              HttpClient.newHttpClient(),
              URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"),
              () -> "key",
              GroqGrader.MODEL,
              store);
      assertThrows(
          GradingCoordinator.Failure.class, () -> grader.grade(store.find(id).orElseThrow()));
      assertEquals(1, store.documents().context(id).read());
      grader.grade(store.find(id).orElseThrow());
      assertEquals(3, calls.get());
      assertEquals(2, store.documents().context(id).read());
    } finally {
      server.stop(0);
    }
  }

  @Test
  public void oldMistakeDataSurvivesAdditiveDatabaseMigration() throws Exception {
    store.claim(id);
    store.finish(id, MistakeTrackerTest.feedback(), "");
    var a = store.find(id).orElseThrow();
    store.saveMistakes(
        a, AssignmentReview.parse(a.feedback(), a), List.of(0), MistakeTrackerTest.NOW);
    try (var c = Database.open("jdbc:sqlite:" + temporary.getRoot().toPath().resolve("vision.db"));
        var statement = c.createStatement()) {
      statement.executeUpdate("ALTER TABLE tracked_mistakes DROP COLUMN pdf_sources");
    }
    var reopened = new MistakeStore(temporary.getRoot().toPath().resolve("vision.db"));
    assertEquals(1, reopened.mistakes().size());
    assertEquals("{}", reopened.mistakes().getFirst().pdfSources());
    assertEquals("Q1: 5", reopened.find(id).orElseThrow().answers());
  }

  @Test
  public void overlongVisualReadingIsSavedButNotSilentlyCutOffForGrading() throws Exception {
    attach(1, "instructions");
    store
        .documents()
        .saveReading(
            store.documents().pages(id).getFirst(), reading("x".repeat(16000), "Graph", ""));
    var grader =
        new GroqGrader(
            HttpClient.newHttpClient(),
            URI.create("http://127.0.0.1:1/unreachable"),
            () -> "key",
            GroqGrader.MODEL,
            store);
    var failure =
        assertThrows(
            GradingCoordinator.Failure.class, () -> grader.grade(store.find(id).orElseThrow()));
    assertTrue(failure.getMessage().contains("Every PDF page has been read"));
    assertTrue(store.find(id).orElseThrow().visualRequirements().contains("x".repeat(16000)));
  }
}
