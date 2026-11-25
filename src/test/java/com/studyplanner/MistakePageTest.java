package com.studyplanner;

import static org.junit.Assert.*;

import com.sun.net.httpserver.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class MistakePageTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  HttpServer server;
  MistakeStore store;
  GradingCoordinator jobs;
  String base;
  final HttpClient client =
      HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

  @Before
  public void setup() throws Exception {
    store = new MistakeStore(temporary.getRoot().toPath().resolve("web.db"));
    jobs =
        new GradingCoordinator(
            store,
            new GradingCoordinator.Grader() {
              public boolean configured() {
                return true;
              }

              public String grade(MistakeStore.Assignment a) {
                return MistakeTrackerTest.feedback();
              }
            },
            Clock.fixed(MistakeTrackerTest.NOW, ZoneOffset.UTC));
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/mistakes",
        new MistakePage(store, jobs, Clock.fixed(MistakeTrackerTest.NOW, ZoneOffset.UTC)));
    server.start();
    base = "http://127.0.0.1:" + server.getAddress().getPort();
  }

  @After
  public void stop() {
    server.stop(0);
    jobs.close();
  }

  String form(String... pairs) {
    var data = new ArrayList<String>();
    for (int i = 0; i < pairs.length; i += 2)
      data.add(
          URLEncoder.encode(pairs[i], StandardCharsets.UTF_8)
              + "="
              + URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8));
    return String.join("&", data);
  }

  HttpResponse<String> post(String... pairs) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create(base + "/mistakes"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form(pairs)))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  HttpResponse<String> get(String query) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create(base + "/mistakes" + query)).GET().build(),
        HttpResponse.BodyHandlers.ofString());
  }

  long create() throws Exception {
    var r =
        post(
            "action",
            "saveInstructions",
            "title",
            "Addition",
            "instructions",
            "Q1: Find 2 + 2.",
            "rubric",
            "Q1 worth 2 marks.",
            "maxMarks",
            "2");
    assertEquals(303, r.statusCode());
    return store.assignments().getFirst().id();
  }

  @Test
  public void guidedFlowSavesGradesSelectsCorrectsAndRetries() throws Exception {
    long id = create();
    assertEquals(
        303, post("action", "saveAnswers", "id", "" + id, "answers", "Q1: 5").statusCode());
    assertEquals(303, post("action", "grade", "id", "" + id).statusCode());
    GroqGradingTest.awaitFinished(store, id);
    String html = get("?id=" + id + "&step=3").body();
    assertTrue(html.contains("Your suggested feedback"));
    assertTrue(html.contains("Q1: 5"));
    String key = MistakeStore.reviewKey(store.find(id).orElseThrow().feedback());
    assertEquals(
        303,
        post(
                "action",
                "saveMistakes",
                "id",
                "" + id,
                "reviewKey",
                key,
                "item",
                "0",
                "question_0",
                "Find 2+2",
                "topic_0",
                "Sums",
                "reason_0",
                "Counting",
                "explanation_0",
                "Four is correct",
                "improvement_0",
                "Count again")
            .statusCode());
    var mistake = store.mistakes().getFirst();
    assertEquals("Sums", mistake.topic());
    assertEquals(
        303,
        post(
                "action",
                "retry",
                "id",
                "" + id,
                "mistakeId",
                "" + mistake.id(),
                "retryAnswer",
                "4",
                "result",
                "CORRECT")
            .statusCode());
    assertEquals("CORRECT", store.mistakes().getFirst().latestResult());
    assertTrue(get("?id=" + id + "&step=4").body().contains("Last self-check: got it"));
    assertTrue(get("?id=" + id + "&step=4").body().contains("Previous attempts (1)"));
    assertEquals("4", store.retries(mistake.id()).getFirst().answer());
  }

  @Test
  public void failedSavePreservesTypedAnswersAndActiveStep() throws Exception {
    long id = create();
    var response = post("action", "saveAnswers", "id", "" + id, "answers", "x".repeat(12001));
    assertEquals(400, response.statusCode());
    assertTrue(response.body().contains("x".repeat(12001)));
    assertTrue(response.body().contains("data-mstep=\"2\""));
    assertEquals("", store.find(id).orElseThrow().answers());
  }

  @Test
  public void staleReviewAndEmptySelectionAreRejected() throws Exception {
    long id = create();
    post("action", "saveAnswers", "id", "" + id, "answers", "Q1: 5");
    jobs.start(id);
    GroqGradingTest.awaitFinished(store, id);
    assertEquals(
        400,
        post("action", "saveMistakes", "id", "" + id, "reviewKey", "old", "item", "0")
            .statusCode());
    assertEquals(
        400,
        post(
                "action",
                "saveMistakes",
                "id",
                "" + id,
                "reviewKey",
                MistakeStore.reviewKey(store.find(id).orElseThrow().feedback()))
            .statusCode());
    assertTrue(store.mistakes().isEmpty());
  }

  @Test
  public void userAndModelTextIsEscaped() throws Exception {
    var r =
        post(
            "action",
            "saveInstructions",
            "title",
            "<script>alert(1)</script>",
            "instructions",
            "<img src=x onerror=alert(2)>");
    assertEquals(303, r.statusCode());
    String html = get("?id=" + store.assignments().getFirst().id()).body();
    assertFalse(html.contains("<script>alert(1)"));
    assertTrue(html.contains("&lt;script&gt;alert(1)"));
  }

  @Test
  public void methodsAndCrossOriginPostsAreRejected() throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create(base + "/mistakes"))
            .header("Origin", "https://evil.example")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString("action=grade&id=1"))
            .build();
    assertEquals(403, client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
    assertEquals(405, get("/import").statusCode());
    assertEquals(404, get("/missing").statusCode());
    assertEquals(400, post("action", "saveInstructions", "action", "grade").statusCode());
  }

  @Test
  public void zeroIdCanShowGlobalPracticeQueueAndStatusIsAvailable() throws Exception {
    assertEquals(200, get("?id=0&step=4").statusCode());
    long id = create();
    var status = get("/status?id=" + id);
    assertEquals(200, status.statusCode());
    assertEquals("DRAFT", AssignmentReview.JSON.readTree(status.body()).path("status").asText());
  }

  HttpResponse<String> upload(String payload) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create(base + "/mistakes/import"))
            .header("Content-Type", "multipart/form-data; boundary=BOUNDARY")
            .POST(HttpRequest.BodyPublishers.ofByteArray(payload.getBytes(StandardCharsets.UTF_8)))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  @Test
  public void fileImportPreviewsLocallyWithoutSavingOrGrading() throws Exception {
    String body =
        "--BOUNDARY\r\n"
            + "Content-Disposition: form-data; name=\"file\"; filename=\"../../answer.txt\"\r\n"
            + "Content-Type: text/plain\r\n\r\n"
            + "Q1: 4\r\n"
            + "--BOUNDARY--\r\n";
    var r = upload(body);
    assertEquals(200, r.statusCode());
    assertEquals("Q1: 4", AssignmentReview.JSON.readTree(r.body()).path("text").asText());
    assertTrue(store.assignments().isEmpty());
  }

  @Test
  public void multipartRejectsMissingBoundaryWrongFieldAndMultipleFiles() throws Exception {
    assertEquals(400, upload("not multipart").statusCode());
    String body =
        "--BOUNDARY\r\n"
            + "Content-Disposition: form-data; name=\"wrong\"; filename=\"a.txt\"\r\n\r\n"
            + "first\r\n"
            + "--BOUNDARY--\r\n";
    assertEquals(400, upload(body).statusCode());
    body =
        body.replace("wrong", "file")
            .replace(
                "--BOUNDARY--\r\n",
                "--BOUNDARY\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"b.txt\"\r\n\r\n"
                    + "second\r\n"
                    + "--BOUNDARY--\r\n");
    assertEquals(400, upload(body).statusCode());
  }

  @Test
  public void createsRealViewFixturesForDomTests() throws Exception {
    long id = create();
    post("action", "saveAnswers", "id", "" + id, "answers", "Q1: 5");
    jobs.start(id);
    GroqGradingTest.awaitFinished(store, id);
    var a = store.find(id).orElseThrow();
    store.saveMistakes(
        a, AssignmentReview.parse(a.feedback(), a), List.of(0), MistakeTrackerTest.NOW);
    String fixtureDirectory = System.getProperty("mistakes.fixture.dir");
    assertTrue(
        MistakeView.render(store, true, id, 3, "", Map.of()).contains("Your suggested feedback"));
    if (fixtureDirectory == null) return;
    Path dir = Path.of(fixtureDirectory);
    Files.createDirectories(dir);
    Files.writeString(
        dir.resolve("mistakes-review.html"), MistakeView.render(store, true, id, 3, "", Map.of()));
    Files.writeString(
        dir.resolve("mistakes-new.html"), MistakeView.render(store, false, 0, 1, "", Map.of()));
    Files.writeString(
        dir.resolve("mistakes-error.html"),
        MistakeView.render(
            store,
            true,
            id,
            2,
            "Please shorten your answer.",
            Map.of("action", List.of("saveAnswers"), "answers", List.of("unsaved longer answer"))));
  }

  @Test
  public void pdfUploadPreservesAllImagesAndServesPreviewWithoutAiCall() throws Exception {
    byte[] pdf = AssignmentFilesTest.pdf(true, 2);
    var body = new java.io.ByteArrayOutputStream();
    body.write(
        "--PDFBOUNDARY\r\nContent-Disposition: form-data; name=\"file\"; filename=\"graph.pdf\"\r\nContent-Type: application/pdf\r\n\r\n"
            .getBytes());
    body.write(pdf);
    body.write("\r\n--PDFBOUNDARY--\r\n".getBytes());
    var response =
        client.send(
            HttpRequest.newBuilder(URI.create(base + "/mistakes/import"))
                .header("Content-Type", "multipart/form-data; boundary=PDFBOUNDARY")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertEquals(200, response.statusCode());
    var result = AssignmentReview.JSON.readTree(response.body());
    String token = result.at("/document/token").asText();
    assertEquals(2, result.at("/document/pages").asInt());
    assertTrue(store.assignments().isEmpty());
    assertEquals(
        303,
        post(
                "action",
                "saveInstructions",
                "title",
                "Graphs",
                "instructions",
                "",
                "instructionsDocument",
                token)
            .statusCode());
    long id = store.assignments().getFirst().id();
    assertEquals(2, store.documents().bindings(id).get("instructions").pages());
    assertEquals("DRAFT", store.find(id).orElseThrow().status());
    var preview =
        client.send(
            HttpRequest.newBuilder(
                    URI.create(base + "/mistakes/page?document=" + token + "&page=2"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofByteArray());
    assertEquals(200, preview.statusCode());
    assertEquals("image/jpeg", preview.headers().firstValue("Content-Type").orElse(""));
    assertNotNull(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(preview.body())));
    assertEquals(400, get("/page?document=" + token + "&page=3").statusCode());
    assertTrue(get("?id=" + id).body().contains("alt=\"PDF page 2\""));
  }

  @Test
  public void pdfFormErrorRetainsNewAttachmentAndCanRenderDomFixture() throws Exception {
    long id = create();
    var doc =
        store
            .documents()
            .importPdf("graph.pdf", AssignmentFilesTest.pdf(true, 2), MistakeTrackerTest.NOW);
    var response =
        post(
            "action",
            "saveInstructions",
            "id",
            "" + id,
            "title",
            "Graphs",
            "instructions",
            "[Attached PDF: graph.pdf — all 2 pages]",
            "instructionsDocument",
            doc.token(),
            "maxMarks",
            "invalid");
    assertEquals(400, response.statusCode());
    assertTrue(response.body().contains("value=\"" + doc.token() + "\""));
    assertTrue(response.body().contains("alt=\"PDF page 2\""));
    assertTrue(store.documents().bindings(id).isEmpty());
    var a = store.find(id).orElseThrow();
    store.save(
        id,
        a.title(),
        a.instructions(),
        a.rubric(),
        a.answers(),
        a.maxMarks(),
        MistakeTrackerTest.NOW,
        Map.of("instructions", doc.token()));
    String html = MistakeView.render(store, true, id, 1, "", Map.of());
    assertTrue(html.contains("data-document-token"));
    String directory = System.getProperty("mistakes.fixture.dir");
    if (directory != null) {
      Path dir = Path.of(directory);
      Files.createDirectories(dir);
      Files.writeString(dir.resolve("mistakes-pdf.html"), html);
      Files.writeString(dir.resolve("mistakes-pdf-error.html"), response.body());
      store.save(
          id,
          a.title(),
          a.instructions(),
          a.rubric(),
          "Q1: 5",
          a.maxMarks(),
          MistakeTrackerTest.NOW);
      store.claim(id);
      Files.writeString(
          dir.resolve("mistakes-pdf-pending.html"),
          MistakeView.render(store, true, id, 3, "", Map.of()));
    }
  }
}
