package com.studyplanner;

import static org.junit.Assert.*;

import com.sun.net.httpserver.*;
import java.math.BigDecimal;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class GroqGradingTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  HttpServer server;
  MistakeStore store;
  long id;
  String base;
  AtomicInteger status = new AtomicInteger(200);
  AtomicReference<String> reply = new AtomicReference<>();
  AtomicReference<String> body = new AtomicReference<>();
  AtomicReference<String> auth = new AtomicReference<>();

  @Before
  public void setup() throws Exception {
    store = new MistakeStore(temporary.getRoot().toPath().resolve("ai.db"));
    id =
        store.save(
            0,
            "Sum",
            "Q1: Find 2 + 2.",
            "Q1 worth 2 marks.",
            "Q1: 5",
            new BigDecimal("2"),
            MistakeTrackerTest.NOW);
    reply.set(envelope(MistakeTrackerTest.feedback(), "stop"));
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/chat",
        e -> {
          body.set(new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          auth.set(e.getRequestHeaders().getFirst("Authorization"));
          e.getResponseHeaders().set("retry-after", "17");
          byte[] bytes = reply.get().getBytes(StandardCharsets.UTF_8);
          e.sendResponseHeaders(status.get(), bytes.length);
          e.getResponseBody().write(bytes);
          e.close();
        });
    server.start();
    base = "http://127.0.0.1:" + server.getAddress().getPort();
  }

  @After
  public void stop() {
    server.stop(0);
  }

  static String envelope(String feedback, String finish) throws Exception {
    return AssignmentReview.JSON.writeValueAsString(
        java.util.Map.of(
            "choices",
            java.util.List.of(
                java.util.Map.of(
                    "finish_reason", finish, "message", java.util.Map.of("content", feedback)))));
  }

  GroqGrader grader(String key) {
    return new GroqGrader(
        HttpClient.newHttpClient(), URI.create(base + "/chat"), () -> key, "openai/gpt-oss-120b");
  }

  @Test
  public void sendsServerCredentialAndStrictSchemaWithoutSecretInPrompt() throws Exception {
    var a = store.find(id).orElseThrow();
    assertEquals(MistakeTrackerTest.feedback(), grader("private-test-key").grade(a));
    assertEquals("Bearer private-test-key", auth.get());
    var request = AssignmentReview.JSON.readTree(body.get());
    assertTrue(request.at("/response_format/json_schema/strict").asBoolean());
    assertEquals("openai/gpt-oss-120b", request.path("model").asText());
    assertTrue(body.get().contains("Q1: 5"));
    assertFalse(body.get().contains("private-test-key"));
  }

  @Test
  public void rateLimitUsesRetryAfterAndDoesNotLeakProviderBody() throws Exception {
    status.set(429);
    reply.set("private provider debug");
    var error =
        assertThrows(
            GradingCoordinator.Failure.class,
            () -> grader("key").grade(store.find(id).orElseThrow()));
    assertEquals(17, error.retryAfter);
    assertTrue(error.getMessage().contains("saved"));
    assertFalse(error.getMessage().contains("debug"));
  }

  @Test
  public void rejectedCredentialAndProviderOutageHaveFriendlyMessages() throws Exception {
    for (int code : new int[] {401, 403, 400, 413, 500}) {
      status.set(code);
      reply.set("DO NOT SHOW THIS");
      var error =
          assertThrows(
              GradingCoordinator.Failure.class,
              () -> grader("key").grade(store.find(id).orElseThrow()));
      assertFalse(error.getMessage().contains("DO NOT"));
    }
  }

  @Test
  public void incompleteResponsesAndBlankFeedbackAreRejected() throws Exception {
    reply.set(envelope(MistakeTrackerTest.feedback(), "length"));
    assertThrows(
        GradingCoordinator.Failure.class, () -> grader("key").grade(store.find(id).orElseThrow()));
    reply.set(envelope("", "stop"));
    assertThrows(
        GradingCoordinator.Failure.class, () -> grader("key").grade(store.find(id).orElseThrow()));
  }

  @Test
  public void oversizedProviderResponseIsRejected() throws Exception {
    reply.set("x".repeat(262145));
    assertThrows(
        GradingCoordinator.Failure.class, () -> grader("key").grade(store.find(id).orElseThrow()));
  }

  @Test
  public void missingOrMalformedCredentialNeverSendsRequest() throws Exception {
    assertFalse(grader("").configured());
    assertThrows(
        GradingCoordinator.Failure.class,
        () -> grader("bad\nkey").grade(store.find(id).orElseThrow()));
    assertNull(body.get());
  }

  static void awaitFinished(MistakeStore store, long id) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
    while ("GRADING".equals(store.find(id).orElseThrow().status()) && System.nanoTime() < deadline)
      Thread.sleep(10);
    assertNotEquals("GRADING", store.find(id).orElseThrow().status());
  }

  @Test
  public void coordinatorRunsInBackgroundAndRejectsDuplicateRequests() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var fake =
        new GradingCoordinator.Grader() {
          public boolean configured() {
            return true;
          }

          public String grade(MistakeStore.Assignment a) throws Exception {
            entered.countDown();
            release.await(3, TimeUnit.SECONDS);
            return MistakeTrackerTest.feedback();
          }
        };
    try (var jobs = new GradingCoordinator(store, fake, Clock.systemUTC())) {
      jobs.start(id);
      assertTrue(entered.await(2, TimeUnit.SECONDS));
      assertEquals("GRADING", store.find(id).orElseThrow().status());
      assertThrows(IllegalArgumentException.class, () -> jobs.start(id));
      release.countDown();
      awaitFinished(store, id);
      assertEquals("REVIEW", store.find(id).orElseThrow().status());
    }
  }

  @Test
  public void quotaFailureKeepsDraftAndAppliesSharedCooldown() throws Exception {
    status.set(429);
    reply.set("{}");
    try (var jobs =
        new GradingCoordinator(
            store, grader("key"), Clock.fixed(MistakeTrackerTest.NOW, ZoneOffset.UTC))) {
      jobs.start(id);
      awaitFinished(store, id);
      assertEquals("FAILED", store.find(id).orElseThrow().status());
      assertEquals("Q1: 5", store.find(id).orElseThrow().answers());
      var failure = assertThrows(IllegalArgumentException.class, () -> jobs.start(id));
      assertTrue(failure.getMessage().contains("cooldown"));
    }
  }

  @Test
  public void noKeyOrNoAnswersPreventsJob() throws Exception {
    try (var jobs = new GradingCoordinator(store, grader(""), Clock.systemUTC())) {
      assertThrows(IllegalArgumentException.class, () -> jobs.start(id));
    }
    var a = store.find(id).orElseThrow();
    store.save(
        id, a.title(), a.instructions(), a.rubric(), "", a.maxMarks(), MistakeTrackerTest.NOW);
    try (var jobs = new GradingCoordinator(store, grader("key"), Clock.systemUTC())) {
      assertThrows(IllegalArgumentException.class, () -> jobs.start(id));
    }
    assertEquals("DRAFT", store.find(id).orElseThrow().status());
  }
}
