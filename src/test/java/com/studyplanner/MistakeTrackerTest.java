package com.studyplanner;

import static org.junit.Assert.*;

import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class MistakeTrackerTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  MistakeStore store;
  long id;
  static final Instant NOW = Instant.parse("2026-11-23T12:00:00Z");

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
            NOW);
  }

  static String feedback() {
    return """
    {"summary":"Check your addition.","basis":"rubric","items":[{
    "question":"Find 2 + 2.","topic":"Addition","status":"incorrect","reason":"Calculation",
    "answer_excerpt":"Q1: 5","requirement_excerpt":"Q1: Find 2 + 2.",
    "explanation":"Two plus two equals four.","improvement":"Count two groups of two.","earned":0,"possible":2}]}
    """;
  }

  MistakeStore.Assignment reviewed() throws Exception {
    assertTrue(store.claim(id));
    store.finish(id, feedback(), "");
    return store.find(id).orElseThrow();
  }

  @Test
  public void draftSurvivesReopenAndKeepsDecimalMarks() throws Exception {
    var reopened = new MistakeStore(temporary.getRoot().toPath().resolve("test.db"));
    assertEquals("Q1: 5", reopened.find(id).orElseThrow().answers());
    assertEquals(new BigDecimal("2"), reopened.find(id).orElseThrow().maxMarks());
  }

  @Test
  public void gradingLocksEditsAndRecoveryKeepsAnswers() throws Exception {
    assertTrue(store.claim(id));
    assertFalse(store.claim(id));
    assertThrows(
        IllegalArgumentException.class,
        () -> store.save(id, "Changed", "instructions", "", "answers", null, NOW));
    store.recoverInterrupted();
    var a = store.find(id).orElseThrow();
    assertEquals("FAILED", a.status());
    assertEquals("Q1: 5", a.answers());
    assertTrue(a.error().contains("saved"));
  }

  @Test
  public void savingSameReviewTwiceDoesNotDuplicatePractice() throws Exception {
    var a = reviewed();
    var r = AssignmentReview.parse(a.feedback(), a);
    store.saveMistakes(a, r, List.of(0, 0), NOW);
    store.saveMistakes(a, r, List.of(0), NOW);
    assertEquals(1, store.mistakes().size());
  }

  @Test
  public void correctionKeepsExistingRetryHistory() throws Exception {
    var a = reviewed();
    var r = AssignmentReview.parse(a.feedback(), a);
    store.saveMistakes(a, r, List.of(0), NOW);
    long mistake = store.mistakes().getFirst().id();
    store.retry(mistake, "4", "CORRECT", NOW);
    var item = r.items().getFirst();
    var corrected =
        new AssignmentReview.Item(
            "What is two plus two?",
            "Basic sums",
            item.status(),
            "Counting",
            item.answerExcerpt(),
            item.requirementExcerpt(),
            item.explanation(),
            item.improvement(),
            item.earned(),
            item.possible());
    store.saveMistakes(a, r, List.of(0), Map.of(0, corrected), NOW);
    var saved = store.mistakes().getFirst();
    assertEquals("Basic sums", saved.topic());
    assertEquals(1, saved.attempts());
    assertEquals(mistake, saved.id());
  }

  @Test
  public void newReviewRevisionCreatesDistinctPracticeSnapshot() throws Exception {
    var a = reviewed();
    store.saveMistakes(a, AssignmentReview.parse(a.feedback(), a), List.of(0), NOW);
    store.save(
        id, "Addition", "Q1: Find 2 + 2.", "Q1 worth 2 marks.", "Q1: 6", new BigDecimal("2"), NOW);
    store.claim(id);
    String newer = feedback().replace("Q1: 5", "Q1: 6");
    store.finish(id, newer, "");
    a = store.find(id).orElseThrow();
    store.saveMistakes(a, AssignmentReview.parse(newer, a), List.of(0), NOW);
    assertEquals(2, store.mistakes().size());
    assertEquals("Q1: 5", store.mistakes().getFirst().originalAnswer());
  }

  @Test
  public void invalidSelectionWritesNothing() throws Exception {
    var a = reviewed();
    var r = AssignmentReview.parse(a.feedback(), a);
    assertThrows(
        IllegalArgumentException.class, () -> store.saveMistakes(a, r, List.of(0, 5), NOW));
    assertTrue(store.mistakes().isEmpty());
  }

  @Test
  public void laterFailedRetryReturnsItemToPracticeGroup() throws Exception {
    var a = reviewed();
    store.saveMistakes(a, AssignmentReview.parse(a.feedback(), a), List.of(0), NOW);
    long first = store.mistakes().getFirst().id();
    long second =
        store.save(0, "Second", a.instructions(), a.rubric(), a.answers(), a.maxMarks(), NOW);
    store.claim(second);
    store.finish(second, feedback(), "");
    var b = store.find(second).orElseThrow();
    store.saveMistakes(b, AssignmentReview.parse(b.feedback(), b), List.of(0), NOW);
    store.retry(first, "4", "CORRECT", NOW);
    assertNotEquals(first, store.mistakes().getFirst().id());
    store.retry(first, "5", "NEEDS_PRACTICE", NOW.plusSeconds(1));
    assertEquals(first, store.mistakes().getFirst().id());
    assertEquals(2, store.mistakes().getFirst().attempts());
  }

  @Test
  public void invalidRetryAndOversizedInputAreRejected() throws Exception {
    assertThrows(IllegalArgumentException.class, () -> store.retry(999, "4", "CORRECT", NOW));
    assertThrows(IllegalArgumentException.class, () -> store.retry(1, "", "CORRECT", NOW));
    assertThrows(
        IllegalArgumentException.class,
        () -> store.save(0, "A", "x".repeat(12000), "", "y", null, NOW));
    assertThrows(
        IllegalArgumentException.class,
        () -> store.save(0, "A", "x", "", "", new BigDecimal("0"), NOW));
  }

  @Test
  public void completeRubricScoreIsCalculatedLocally() throws Exception {
    var r = AssignmentReview.parse(feedback(), store.find(id).orElseThrow());
    assertTrue(r.hasScore());
    assertEquals(0, r.earned().intValue());
    assertEquals(2, r.possible().intValue());
  }

  @Test
  public void fabricatedQuoteRequiresReviewAndWithholdsScore() throws Exception {
    var r =
        AssignmentReview.parse(
            feedback().replace("Q1: 5", "not in answer"), store.find(id).orElseThrow());
    assertFalse(r.hasScore());
    assertEquals("needs_review", r.items().getFirst().status());
  }

  @Test
  public void correctWithoutEvidenceAlsoWithholdsScore() throws Exception {
    var r =
        AssignmentReview.parse(
            feedback().replace("incorrect", "correct").replace("\"Q1: 5\"", "\"\""),
            store.find(id).orElseThrow());
    assertFalse(r.hasScore());
  }

  @Test
  public void wrongTotalsAndInvalidNumericMarksAreNotPresentedAsGrades() throws Exception {
    var a = store.find(id).orElseThrow();
    for (String value : List.of("3", "-2", "null", "\"2\"", "999999999999999")) {
      var r =
          AssignmentReview.parse(feedback().replace("\"possible\":2", "\"possible\":" + value), a);
      assertFalse(value, r.hasScore());
    }
    assertFalse(
        AssignmentReview.parse(feedback().replace("\"earned\":0", "\"earned\":3"), a).hasScore());
  }

  @Test
  public void insufficientInformationAndImaginaryRubricWithholdScore() throws Exception {
    var a = store.find(id).orElseThrow();
    assertFalse(
        AssignmentReview.parse(feedback().replace("\"rubric\"", "\"insufficient_information\""), a)
            .hasScore());
    store.save(id, a.title(), a.instructions(), "", a.answers(), a.maxMarks(), NOW);
    assertFalse(AssignmentReview.parse(feedback(), store.find(id).orElseThrow()).hasScore());
  }

  @Test
  public void malformedEmptyOrUnusableFeedbackIsRejected() throws Exception {
    var a = store.find(id).orElseThrow();
    for (String input :
        List.of(
            "not json",
            "{}",
            feedback().replace("Addition", ""),
            feedback().replace("incorrect", "magic"),
            feedback().replace("\"items\":[{", "\"items\":[] ,\"other\":[{"))) {
      assertThrows(IllegalArgumentException.class, () -> AssignmentReview.parse(input, a));
    }
  }
}
