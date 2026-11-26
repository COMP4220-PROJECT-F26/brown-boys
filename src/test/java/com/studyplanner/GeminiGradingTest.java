package com.studyplanner;

import static org.junit.Assert.*;

import com.sun.net.httpserver.*;
import java.math.BigDecimal;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class GeminiGradingTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  MistakeStore store;
  long id;
  HttpServer server;
  URI endpoint;
  List<com.fasterxml.jackson.databind.JsonNode> requests = new CopyOnWriteArrayList<>();
  AtomicInteger responseCode = new AtomicInteger(200);
  AtomicReference<String> finish = new AtomicReference<>("STOP");
  AtomicReference<String> header = new AtomicReference<>();
  AtomicReference<String> assessment = new AtomicReference<>();
  static final String SECRET = "AQ.synthetic_test_credential_not_real";

  static String source(String role, String excerpt) {
    return "{\"role\":\""
        + role
        + "\",\"page\":0,\"excerpt\":\""
        + excerpt
        + "\",\"kind\":\"text\"}";
  }

  static String reference() {
    return "{\"items\":[{\"question\":\"Q1\",\"topic\":\"Addition\",\"question_text\":\"Q1: Find 2"
               + " + 2.\",\"reference_answer\":\"4\",\"expected_expression\":\"2+2\",\"uncertainty\":\"\",\"sources\":["
        + source("instructions", "Q1: Find 2 + 2.")
        + "]}]}";
  }

  static String assessment() {
    return "{\"items\":[{\"question\":\"Q1\",\"status\":\"correct\",\"reason\":\"Calculation\",\"explanation\":\"Synthetic"
               + " AI judgment.\",\"improvement\":\"Check"
               + " arithmetic.\",\"student_expression\":\"5\",\"earned\":2,\"possible\":2,\"answer_sources\":["
        + source("answers", "Q1: 5")
        + "]}]}";
  }

  @Before
  public void setup() throws Exception {
    store = new MistakeStore(temporary.getRoot().toPath().resolve("test.db"));
    id =
        store.save(
            0,
            "Addition",
            "Q1: Find 2 + 2.",
            "Q1 worth 2 marks.",
            "Q1: 5",
            new BigDecimal("2"),
            MistakeTrackerTest.NOW);
    store.reviewSettings(id, "Q1", "");
    assessment.set(assessment());
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/gemini",
        e -> {
          try {
            header.set(e.getRequestHeaders().getFirst("x-goog-api-key"));
            var request = AssignmentReview.JSON.readTree(e.getRequestBody().readAllBytes());
            requests.add(request);
            boolean isReference =
                request
                    .at("/generationConfig/responseFormat/text/schema")
                    .toString()
                    .contains("reference_answer");
            String content = isReference ? reference() : assessment.get();
            byte[] response =
                responseCode.get() == 200
                    ? AssignmentReview.JSON.writeValueAsBytes(
                        Map.of(
                            "candidates",
                            List.of(
                                Map.of(
                                    "finishReason",
                                    finish.get(),
                                    "content",
                                    Map.of("parts", List.of(Map.of("text", content)))))))
                    : "PRIVATE_PROVIDER_DETAILS".getBytes();
            e.sendResponseHeaders(responseCode.get(), response.length);
            e.getResponseBody().write(response);
            e.close();
          } catch (Exception error) {
            throw new RuntimeException(error);
          }
        });
    server.start();
    endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/gemini");
  }

  @After
  public void close() {
    server.stop(0);
  }

  MathVerifier verifier() {
    return new MathVerifier() {
      @Override
      public Result check(String expected, String actual) {
        return new Result(
            "mismatch", "4", "5", "Synthetic bridge result; actual math is covered separately.");
      }
    };
  }

  GeminiGrader grader() {
    return new GeminiGrader(store, HttpClient.newHttpClient(), endpoint, () -> SECRET, verifier());
  }

  @Test
  public void questionsAreReviewedBeforeAnswersAndFalseCorrectIsOverridden() throws Exception {
    var progress = new ArrayList<String>();
    String feedback = grader().grade(store.find(id).orElseThrow(), progress::add);
    assertEquals(2, requests.size());
    assertFalse(requests.get(0).toString().contains("Q1: 5"));
    assertTrue(requests.get(1).toString().contains("Q1: 5"));
    assertEquals(SECRET, header.get());
    assertFalse(requests.get(0).toString().contains(SECRET));
    assertFalse(requests.get(1).toString().contains(SECRET));
    var review = AssignmentReview.parse(feedback, store.find(id).orElseThrow());
    assertEquals("needs_review", review.items().getFirst().status());
    assertFalse(review.hasScore());
    assertTrue(review.items().getFirst().verification().contains("differ"));
    assertTrue(progress.stream().anyMatch(x -> x.contains("Stage 3")));
  }

  @Test
  public void completedReferenceIsReusedAfterAnswerEditsButNotInstructionEdits() throws Exception {
    grader().grade(store.find(id).orElseThrow());
    var a = store.find(id).orElseThrow();
    store.save(
        id,
        a.title(),
        a.instructions(),
        a.rubric(),
        "Q1: 5\nExtra answer draft",
        a.maxMarks(),
        a.created());
    grader().grade(store.find(id).orElseThrow());
    assertEquals(3, requests.size());
    a = store.find(id).orElseThrow();
    store.save(
        id,
        a.title(),
        a.instructions() + " Explain.",
        a.rubric(),
        a.answers(),
        a.maxMarks(),
        a.created());
    grader().grade(store.find(id).orElseThrow());
    assertEquals(5, requests.size());
  }

  @Test
  public void explicitRereadRefreshesIndependentReference() throws Exception {
    grader().grade(store.find(id).orElseThrow());
    grader().grade(store.find(id).orElseThrow(), message -> {}, true);
    assertEquals(4, requests.size());
    assertTrue(
        requests
            .get(2)
            .at("/generationConfig/responseFormat/text/schema")
            .toString()
            .contains("reference_answer"));
  }

  @Test
  public void originalPdfBytesGoInNativePartsAndAnswersStayOutOfFirstStage() throws Exception {
    byte[] questions = AssignmentFilesTest.pdf(true, 2), answers = AssignmentFilesTest.pdf(true, 1);
    var q = store.documents().importPdf("questions.pdf", questions, MistakeTrackerTest.NOW);
    var a = store.documents().importPdf("answers.pdf", answers, MistakeTrackerTest.NOW);
    var saved = store.find(id).orElseThrow();
    store.save(
        id,
        saved.title(),
        saved.instructions(),
        saved.rubric(),
        saved.answers(),
        saved.maxMarks(),
        saved.created(),
        Map.of("instructions", q.token(), "answers", a.token()));
    grader().grade(store.find(id).orElseThrow());
    var first = new ArrayList<byte[]>();
    var second = new ArrayList<byte[]>();
    for (var part : requests.get(0).at("/contents/0/parts"))
      if (part.has("inlineData"))
        first.add(Base64.getDecoder().decode(part.at("/inlineData/data").asText()));
    for (var part : requests.get(1).at("/contents/0/parts"))
      if (part.has("inlineData"))
        second.add(Base64.getDecoder().decode(part.at("/inlineData/data").asText()));
    assertEquals(1, first.size());
    assertEquals(2, second.size());
    assertArrayEquals(questions, first.getFirst());
    assertTrue(second.stream().anyMatch(x -> Arrays.equals(x, answers)));
    assertArrayEquals(questions, store.documents().pdf(q.token()));
  }

  @Test
  public void oldPageOnlyUploadReconstructsEveryPage() throws Exception {
    var q =
        store
            .documents()
            .importPdf("old.pdf", AssignmentFilesTest.pdf(false, 2), MistakeTrackerTest.NOW);
    try (var c = Database.open("jdbc:sqlite:" + temporary.getRoot().toPath().resolve("test.db"));
        var s = c.createStatement()) {
      s.executeUpdate("DELETE FROM native_pdf_sources");
    }
    try (var pdf = org.apache.pdfbox.Loader.loadPDF(store.documents().pdf(q.token()))) {
      assertEquals(2, pdf.getNumberOfPages());
    }
    assertArrayEquals(store.documents().pdf(q.token()), store.documents().pdf(q.token()));
  }

  @Test
  public void missingQuestionsAndOutOfRangeEvidenceAreRejected() throws Exception {
    assessment.set("{\"items\":[]}");
    assertThrows(
        IllegalArgumentException.class, () -> grader().grade(store.find(id).orElseThrow()));
    assessment.set(assessment().replace("\"page\":0", "\"page\":99"));
    assertThrows(
        IllegalArgumentException.class, () -> grader().grade(store.find(id).orElseThrow()));
  }

  @Test
  public void ungroundedQuoteAndVisualClaimsRequireReview() throws Exception {
    for (String proposal :
        List.of(
            assessment().replace("Q1: 5", "invented answer"),
            assessment().replace("\"kind\":\"text\"", "\"kind\":\"visual\""))) {
      assessment.set(proposal);
      var review =
          AssignmentReview.parse(
              grader().grade(store.find(id).orElseThrow()), store.find(id).orElseThrow());
      assertEquals("needs_review", review.items().getFirst().status());
      assertFalse(review.hasScore());
    }
  }

  @Test
  public void noRubricMeansNoOverallGradeEvenIfAiInventsMarks() throws Exception {
    var a = store.find(id).orElseThrow();
    store.save(id, a.title(), a.instructions(), "", a.answers(), null, a.created());
    var review =
        AssignmentReview.parse(
            grader().grade(store.find(id).orElseThrow()), store.find(id).orElseThrow());
    assertFalse(review.hasScore());
    assertTrue(review.scoreNote().contains("No marking rubric"));
  }

  @Test
  public void truncatedResponseIsRejectedBeforeCaching() throws Exception {
    finish.set("MAX_TOKENS");
    assertThrows(
        GradingCoordinator.Failure.class, () -> grader().grade(store.find(id).orElseThrow()));
    assertEquals(1, requests.size());
  }

  @Test
  public void quotaErrorsPreserveCompletedIndependentStage() throws Exception {
    assessment.set("{\"items\":[]}");
    assertThrows(
        IllegalArgumentException.class, () -> grader().grade(store.find(id).orElseThrow()));
    responseCode.set(429);
    var failure =
        assertThrows(
            GradingCoordinator.Failure.class, () -> grader().grade(store.find(id).orElseThrow()));
    assertFalse(failure.getMessage().contains("PRIVATE_PROVIDER"));
    assertEquals(3, requests.size());
    assertFalse(
        requests
            .get(2)
            .at("/generationConfig/responseFormat/text/schema")
            .toString()
            .contains("reference_answer"));
  }

  @Test
  public void zeroAndDailyQuotaAreNotRetried() throws Exception {
    for (String message : List.of("quota RequestsPerDay exceeded", "quota limit: 0")) {
      var error =
          GeminiGrader.providerFailure(
              429,
              AssignmentReview.JSON.writeValueAsBytes(Map.of("error", Map.of("message", message))),
              "18");
      assertEquals(0, error.retryAfter);
    }
  }

  @Test
  public void sourceLinksAreRenderedAndUntrustedMarkupEscaped() throws Exception {
    String feedback = grader().grade(store.find(id).orElseThrow());
    store.claim(id);
    store.finish(id, feedback, "");
    String page = MistakeView.render(store, true, id, 3, "", Map.of());
    assertTrue(page.contains("Answer needs a check"));
    assertTrue(page.contains("Check the source evidence"));
    assertTrue(page.contains("Local math check"));
    assertFalse(page.contains("Check my work with Groq"));
    String fixtureDirectory = System.getProperty("mistakes.fixture.dir");
    if (fixtureDirectory != null)
      Files.writeString(Path.of(fixtureDirectory, "mistakes-gemini.html"), page);
  }

  @Test
  public void realMathBridgeCatchesKnownPolynomialDiscrepancyWhenInstalled() {
    Assume.assumeTrue(Files.isExecutable(Path.of(".math-env/bin/python3")));
    var check =
        new MathVerifier()
            .check("(x-(-b+sqrt(b**2-4*c))/2)*(x-(-b-sqrt(b**2-4*c))/2)", "x**2+b*x+a*c");
    assertEquals("mismatch", check.result());
    assertTrue(check.expected().contains("c"));
  }

  @Test
  public void cancellingDoesNotAllowLateCompletionToOverwriteSavedState() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var fake =
        new GradingCoordinator.Grader() {
          public boolean configured() {
            return true;
          }

          public String grade(MistakeStore.Assignment a) throws Exception {
            entered.countDown();
            try {
              release.await();
            } catch (InterruptedException ignored) {
            }
            return MistakeTrackerTest.feedback();
          }
        };
    try (var jobs = new GradingCoordinator(store, fake, Clock.systemUTC())) {
      jobs.start(id);
      assertTrue(entered.await(2, TimeUnit.SECONDS));
      jobs.cancel(id);
      release.countDown();
      long other =
          store.save(
              0, "Second assignment", "Q1: Find 2 + 2.", "", "Q1: 5", null, MistakeTrackerTest.NOW);
      jobs.start(other);
      GroqGradingTest.awaitFinished(store, other);
      assertEquals("FAILED", store.find(id).orElseThrow().status());
      assertTrue(store.find(id).orElseThrow().error().contains("cancelled"));
      assertThrows(IllegalArgumentException.class, () -> jobs.cancel(id));
    }
  }
}
