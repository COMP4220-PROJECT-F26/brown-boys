package com.studyplanner;

import static org.junit.Assert.*;

import java.net.http.HttpClient;
import java.util.*;
import org.junit.*;

public class ReviewSafetyTest {
  GeminiGradingTest fixture;

  @Before
  public void setup() throws Exception {
    fixture = new GeminiGradingTest();
    fixture.temporary.create();
    fixture.setup();
  }

  @After
  public void close() {
    fixture.close();
    fixture.temporary.delete();
  }

  @Test
  public void missingConfirmedQuestionRejectsReviewBeforeComparingAnswers() throws Exception {
    fixture.store.reviewSettings(fixture.id, "Q1, Q2", "");
    var error =
        assertThrows(
            IllegalArgumentException.class,
            () -> fixture.grader().grade(fixture.store.find(fixture.id).orElseThrow()));
    assertTrue(error.getMessage().contains("confirmed IDs"));
    assertEquals(1, fixture.requests.size());
  }

  @Test
  public void emptyQuestionListDoesNotSpendApiQuota() throws Exception {
    fixture.store.reviewSettings(fixture.id, "", "");
    assertThrows(
        GradingCoordinator.Failure.class,
        () -> fixture.grader().grade(fixture.store.find(fixture.id).orElseThrow()));
    assertTrue(fixture.requests.isEmpty());
  }

  AssignmentReview score(String allocations) throws Exception {
    var a = fixture.store.find(fixture.id).orElseThrow();
    fixture.store.save(
        a.id(), a.title(), a.instructions(), "Answer key: Q1 = 4.", "Q1: 4", null, a.created());
    fixture.store.reviewSettings(a.id(), "Q1", allocations);
    var evidence = new GeminiEvidence(fixture.store, fixture.store.find(a.id()).orElseThrow());
    var refs =
        GeminiReview.reference(
            AssignmentReview.JSON.readTree(GeminiGradingTest.reference()), evidence);
    var proposed =
        AssignmentReview.JSON.readTree(
            GeminiGradingTest.assessment()
                .replace("Q1: 5", "Q1: 4")
                .replace("\"student_expression\":\"5\"", "\"student_expression\":\"4\""));
    var marks = ReviewRequirements.marks(allocations, List.of("Q1"));
    var result = GeminiReview.combine(proposed, refs, evidence, new MathVerifier(), marks);
    return AssignmentReview.parse(result, fixture.store.find(a.id()).orElseThrow());
  }

  @Test
  public void answerKeyWithoutPointAllocationsCannotProduceScore() throws Exception {
    assertFalse(score("").hasScore());
  }

  @Test
  public void inventedMaximumCannotOverrideConfirmedMaximum() throws Exception {
    assertFalse(score("Q1=3").hasScore());
  }

  @Test
  public void confirmedPointAllocationPermitsSuggestedScore() throws Exception {
    var review = score("Q1=2");
    assertTrue(review.hasScore());
    assertEquals("2", review.possible().toPlainString());
  }

  @Test
  public void invalidOrIncompleteAllocationsRejected() {
    assertThrows(
        IllegalArgumentException.class,
        () -> ReviewRequirements.marks("Q1=2", List.of("Q1", "Q2")));
    assertThrows(
        IllegalArgumentException.class, () -> ReviewRequirements.marks("Q1=-1", List.of("Q1")));
    assertThrows(IllegalArgumentException.class, () -> ReviewRequirements.ids("Q1,Q1"));
  }

  @Test
  public void changedConfirmationInvalidatesOldFeedback() throws Exception {
    fixture.store.claim(fixture.id);
    fixture.store.finish(fixture.id, MistakeTrackerTest.feedback(), "");
    fixture.store.reviewSettings(fixture.id, "Q1,Q2", "");
    var a = fixture.store.find(fixture.id).orElseThrow();
    assertEquals("DRAFT", a.status());
    assertEquals("", a.feedback());
    assertEquals("Q1, Q2", fixture.store.reviewSetting(fixture.id, "ids"));
  }

  @Test
  public void zeroQuotaHasPriorityOverDailyMetricAndNeverRetries() throws Exception {
    var error =
        GeminiGrader.providerFailure(
            429,
            AssignmentReview.JSON.writeValueAsBytes(
                Map.of("error", Map.of("message", "RequestsPerDay limit: 0"))),
            "18");
    assertTrue(error.getMessage().contains("no free quota"));
    assertEquals(0, error.retryAfter);
  }

  @Test
  public void oversizedRetryDelayIsSafe() {
    var error =
        GeminiGrader.providerFailure(
            429,
            "{\"error\":{\"details\":[{\"retryDelay\":\"9999999999999999999999s\"}]}}".getBytes(),
            "");
    assertEquals(0, error.retryAfter);
  }

  @Test
  public void serviceErrorsHaveOneBoundedRetryAndDoNotExposeProviderBody() throws Exception {
    fixture.responseCode.set(503);
    var waits = new ArrayList<Long>();
    var grader =
        new GeminiGrader(
            fixture.store,
            HttpClient.newHttpClient(),
            fixture.endpoint,
            () -> GeminiGradingTest.SECRET,
            fixture.verifier(),
            waits::add);
    var error =
        assertThrows(
            GradingCoordinator.Failure.class,
            () -> grader.grade(fixture.store.find(fixture.id).orElseThrow()));
    assertEquals(List.of(5000L), waits);
    assertEquals(2, fixture.requests.size());
    assertFalse(error.getMessage().contains("PRIVATE_PROVIDER_DETAILS"));
    assertTrue(error.getMessage().contains("503"));
  }

  @Test
  public void questionConfirmationFieldsAreVisibleAndEscaped() throws Exception {
    fixture.store.reviewSettings(fixture.id, "Q1", "");
    String page = MistakeView.render(fixture.store, true, fixture.id, 3, "", Map.of());
    assertTrue(page.contains("name=\"expectedQuestions\""));
    assertTrue(page.contains("name=\"questionMarks\""));
    assertTrue(page.contains("An answer key alone does not define marks"));
  }

  @Test
  public void freeProjectConfirmationIsRequiredAndBoundToTheKey() throws Exception {
    var directory = fixture.temporary.newFolder("config").toPath();
    String key = "synthetic.key.not.real";
    assertEquals("", GeminiGrader.confirmedKey(key, directory));
    String digest =
        HexFormat.of()
            .formatHex(
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    java.nio.file.Files.writeString(directory.resolve("gemini.free-project"), digest);
    assertEquals(key, GeminiGrader.confirmedKey(key, directory));
    assertEquals("", GeminiGrader.confirmedKey("different.synthetic.key", directory));
  }

  @Test
  public void olderGeminiFeedbackCannotDisplayUnconfirmedScore() throws Exception {
    var review = score("Q1=2");
    assertTrue(review.hasScore());
    var a = fixture.store.find(fixture.id).orElseThrow();
    var root = AssignmentReview.JSON.createObjectNode();
    root.put("pipeline", "gemini-independent-v1");
    root.put("basis", "rubric");
    root.put("summary", "Old result");
    var item = root.putArray("items").addObject();
    item.put("question", "Q1");
    item.put("topic", "Addition");
    item.put("status", "correct");
    item.put("reason", "Calculation");
    item.put("answer_excerpt", "Q1: 4");
    item.put("requirement_excerpt", "Q1: Find 2 + 2.");
    item.put("explanation", "4");
    item.put("improvement", "");
    item.put("verification", "");
    item.put("earned", 2);
    item.put("possible", 2);
    item.putArray("sources");
    assertFalse(AssignmentReview.parse(root.toString(), a).hasScore());
  }

  private String presentationReview(
      String proposalStatus, boolean uncertainReading, String mathResult) throws Exception {
    var evidence = new GeminiEvidence(fixture.store, fixture.store.find(fixture.id).orElseThrow());
    var reference = AssignmentReview.JSON.readTree(GeminiGradingTest.reference());
    if (uncertainReading)
      ((com.fasterxml.jackson.databind.node.ObjectNode) reference.path("items").get(0))
          .put("uncertainty", "Confirm formula on page");
    var proposal = AssignmentReview.JSON.readTree(GeminiGradingTest.assessment());
    ((com.fasterxml.jackson.databind.node.ObjectNode) proposal.path("items").get(0))
        .put("status", proposalStatus);
    var verifier =
        new MathVerifier() {
          @Override
          public Result check(String expected, String actual) {
            return new Result(mathResult, "4", "5", "Test scope");
          }
        };
    return GeminiReview.combine(
        proposal, GeminiReview.reference(reference, evidence), evidence, verifier);
  }

  @Test
  public void visualCheckDoesNotEraseSuggestedMistakeOrPermitAScore() throws Exception {
    var a = fixture.store.find(fixture.id).orElseThrow();
    var review = AssignmentReview.parse(presentationReview("incorrect", true, "unsupported"), a);
    var item = review.items().getFirst();
    assertEquals("needs_review", item.status());
    assertEquals("incorrect", item.proposedStatus());
    assertEquals("mistakes", item.group());
    assertTrue(item.readingCheck());
    assertFalse(review.hasScore());
  }

  @Test
  public void visualCheckOnAnAgreedAnswerIsNotCountedAsAMistake() throws Exception {
    var a = fixture.store.find(fixture.id).orElseThrow();
    var review = AssignmentReview.parse(presentationReview("correct", true, "unsupported"), a);
    assertEquals("reading", review.items().getFirst().group());
    assertEquals("needs_review", review.items().getFirst().status());
    assertFalse(review.hasScore());
  }

  @Test
  public void localDisagreementStaysUnresolvedEvenIfAiSaysCorrect() throws Exception {
    var a = fixture.store.find(fixture.id).orElseThrow();
    var item =
        AssignmentReview.parse(presentationReview("correct", false, "mismatch"), a)
            .items()
            .getFirst();
    assertTrue(item.mathDisagreement());
    assertEquals("uncertain", item.group());
    assertEquals("needs_review", item.status());
  }

  @Test
  public void olderFeedbackDoesNotInventAnOriginalVerdict() throws Exception {
    var json = AssignmentReview.JSON.readTree(presentationReview("incorrect", true, "unsupported"));
    var item = (com.fasterxml.jackson.databind.node.ObjectNode) json.path("items").get(0);
    item.remove(List.of("proposed_status", "reading_check", "math_disagreement"));
    var a = fixture.store.find(fixture.id).orElseThrow();
    assertEquals(
        "uncertain", AssignmentReview.parse(json.toString(), a).items().getFirst().group());
  }

  @Test
  public void groupedViewPreservesOriginalSelectionIndexAndSavedRetry() throws Exception {
    var a = fixture.store.find(fixture.id).orElseThrow();
    var json = AssignmentReview.JSON.readTree(presentationReview("correct", false, "unsupported"));
    var items = (com.fasterxml.jackson.databind.node.ArrayNode) json.path("items");
    var wrong = items.get(0).deepCopy();
    ((com.fasterxml.jackson.databind.node.ObjectNode) wrong).put("question", "Q2 <test>");
    ((com.fasterxml.jackson.databind.node.ObjectNode) wrong).put("proposed_status", "incorrect");
    ((com.fasterxml.jackson.databind.node.ObjectNode) wrong).put("status", "needs_review");
    items.add(wrong);
    fixture.store.claim(a.id());
    fixture.store.finish(a.id(), json.toString(), "");
    a = fixture.store.find(a.id()).orElseThrow();
    String html = MistakeView.render(fixture.store, true, a.id(), 3, "", Map.of());
    assertTrue(html.indexOf("Q2 &lt;test&gt;") < html.indexOf("AI: looks correct</span>"));
    assertTrue(html.contains("value=\"1\""));
    assertTrue(html.contains("data-selected-count"));
    fixture.store.saveMistakes(
        a, AssignmentReview.parse(a.feedback(), a), List.of(1), MistakeTrackerTest.NOW);
    assertEquals("Q2 <test>", fixture.store.mistakes().getFirst().question());
    String directory = System.getProperty("mistakes.fixture.dir");
    if (directory != null)
      java.nio.file.Files.writeString(
          java.nio.file.Path.of(directory).resolve("mistakes-grouped.html"), html);
  }
}
