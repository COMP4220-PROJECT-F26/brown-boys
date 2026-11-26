package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.*;

/**
 * Validated provider feedback. A well-formed JSON response is not proof that a grade is correct.
 */
public record AssignmentReview(String summary, String basis, List<Item> items, String scoreNote) {
  public static final ObjectMapper JSON = new ObjectMapper();

  public record Item(
      String question,
      String topic,
      String status,
      String reason,
      String answerExcerpt,
      String requirementExcerpt,
      String explanation,
      String improvement,
      BigDecimal earned,
      BigDecimal possible,
      List<Source> sources,
      String verification,
      String proposedStatus,
      boolean readingCheck,
      boolean mathDisagreement) {
    public Item(
        String question,
        String topic,
        String status,
        String reason,
        String answerExcerpt,
        String requirementExcerpt,
        String explanation,
        String improvement,
        BigDecimal earned,
        BigDecimal possible,
        List<Source> sources,
        String verification) {
      this(
          question,
          topic,
          status,
          reason,
          answerExcerpt,
          requirementExcerpt,
          explanation,
          improvement,
          earned,
          possible,
          sources,
          verification,
          status,
          false,
          false);
    }

    public String group() {
      if (mathDisagreement) return "uncertain";
      if (Set.of("incorrect", "partly_correct").contains(proposedStatus)) return "mistakes";
      if (proposedStatus.equals("correct") && readingCheck) return "reading";
      if (status.equals("correct")) return "correct";
      return "uncertain";
    }

    public Item(
        String question,
        String topic,
        String status,
        String reason,
        String answerExcerpt,
        String requirementExcerpt,
        String explanation,
        String improvement,
        BigDecimal earned,
        BigDecimal possible) {
      this(
          question,
          topic,
          status,
          reason,
          answerExcerpt,
          requirementExcerpt,
          explanation,
          improvement,
          earned,
          possible,
          List.of(),
          "");
    }
  }

  public record Source(String role, String token, int page, String excerpt, boolean textMatched) {}

  public AssignmentReview {
    items = List.copyOf(items);
  }

  public BigDecimal earned() {
    return items.stream()
        .map(Item::earned)
        .filter(Objects::nonNull)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  public BigDecimal possible() {
    return items.stream()
        .map(Item::possible)
        .filter(Objects::nonNull)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  public boolean hasScore() {
    return scoreNote.isEmpty()
        && !items.isEmpty()
        && items.stream().allMatch(i -> i.earned() != null && i.possible() != null)
        && possible().signum() > 0;
  }

  public static AssignmentReview parse(String content, MistakeStore.Assignment assignment) {
    try {
      JsonNode root = JSON.readTree(content);
      if (root != null
          && Set.of("gemini-independent-v1", "gemini-independent-v2")
              .contains(root.path("pipeline").asText()))
        return GeminiReview.parse(root, assignment);
      if (root == null || !root.isObject() || !root.path("items").isArray()) {
        throw new IllegalArgumentException("The AI response did not contain usable feedback.");
      }
      String basis = text(root, "basis", 40);
      if (!Set.of("rubric", "instructions", "insufficient_information").contains(basis)) {
        throw new IllegalArgumentException("The AI response used an unsupported grading basis.");
      }
      var items = new ArrayList<Item>();
      String note = "";
      if ("rubric".equals(basis) && assignment.rubric().isBlank()) {
        basis = "instructions";
        note = "The AI claimed a rubric that was not supplied. The overall score was withheld.";
      }
      for (JsonNode n : root.path("items")) {
        if (items.size() >= 20)
          throw new IllegalArgumentException(
              "Too many feedback items. Check a smaller part of the assignment.");
        String status = text(n, "status", 30);
        if (!Set.of("correct", "partly_correct", "incorrect", "needs_review").contains(status)) {
          throw new IllegalArgumentException("The AI response used an unsupported result.");
        }
        String answer = text(n, "answer_excerpt", 1800);
        String requirement = text(n, "requirement_excerpt", 1800);
        String explanation = text(n, "explanation", 4000);
        String improvement = text(n, "improvement", 4000);
        boolean unsupported =
            (!answer.isEmpty()
                    && !contains(assignment.answers() + "\n" + assignment.visualAnswers(), answer))
                || (!requirement.isEmpty()
                    && !contains(
                        assignment.instructions()
                            + "\n"
                            + assignment.rubric()
                            + "\n"
                            + assignment.visualRequirements(),
                        requirement));
        if (unsupported || answer.isEmpty() || requirement.isEmpty()) {
          status = "needs_review";
          explanation =
              "The AI could not provide matching evidence from your submission. Review this"
                  + " suggestion. "
                  + explanation;
        }
        BigDecimal earned = number(n.get("earned"));
        BigDecimal possible = number(n.get("possible"));
        if ("needs_review".equals(status)
            || earned == null
            || possible == null
            || earned.signum() < 0
            || possible.signum() <= 0
            || earned.compareTo(possible) > 0) {
          earned = null;
          possible = null;
          note = "A complete score was withheld because some answers or marks need review.";
        }
        if (text(n, "question", 300).isEmpty()
            || text(n, "topic", 150).isEmpty()
            || explanation.isEmpty()) {
          throw new IllegalArgumentException(
              "The AI feedback is missing a question, topic or explanation. Check a smaller"
                  + " section.");
        }
        items.add(
            new Item(
                text(n, "question", 300),
                text(n, "topic", 150),
                status,
                text(n, "reason", 150),
                answer,
                requirement,
                explanation,
                improvement,
                earned,
                possible));
      }
      if (items.isEmpty())
        throw new IllegalArgumentException(
            "The AI returned no feedback items. Check the instructions and answers, then try"
                + " again.");
      if ("insufficient_information".equals(basis))
        note = "There is not enough information for a complete score.";
      if (assignment.visualUncertain())
        note =
            "Some PDF pages or visual details need review. Check the page readings; the overall"
                + " score was withheld.";
      var review = new AssignmentReview(text(root, "summary", 6000), basis, items, note);
      if (assignment.maxMarks() != null
          && review.possible().compareTo(assignment.maxMarks()) != 0) {
        review =
            new AssignmentReview(
                review.summary(),
                basis,
                items,
                "The item marks do not add up to your total marks. Feedback is available, but the"
                    + " overall score was withheld.");
      }
      return review;
    } catch (IllegalArgumentException exception) {
      throw exception;
    } catch (Exception exception) {
      throw new IllegalArgumentException(
          "The AI response could not be read. Your saved answers are safe; try a smaller section.");
    }
  }

  private static boolean contains(String source, String quote) {
    return source.replaceAll("\\s+", " ").strip().contains(quote.replaceAll("\\s+", " ").strip());
  }

  private static String text(JsonNode node, String field, int maximum) {
    JsonNode value = node.get(field);
    if (value == null || !value.isTextual() || value.textValue().length() > maximum) {
      throw new IllegalArgumentException(
          "The AI response has an invalid " + field.replace('_', ' ') + " field.");
    }
    return value.textValue().strip();
  }

  private static BigDecimal number(JsonNode value) {
    if (value == null || value.isNull()) return null;
    if (!value.isNumber()) return null;
    try {
      BigDecimal result = value.decimalValue();
      return result.precision() <= 12 && result.scale() <= 4 ? result : null;
    } catch (ArithmeticException exception) {
      return null;
    }
  }
}
