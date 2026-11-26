package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import java.math.BigDecimal;
import java.util.*;

/** Normalizes AI proposals with server-owned evidence and local math results. */
final class GeminiReview {
  static final String PIPELINE = "gemini-independent-v2";

  static String text(JsonNode n, String field, int max) {
    var v = n.get(field);
    if (v == null || !v.isTextual() || v.asText().length() > max)
      throw new IllegalArgumentException(
          "The AI feedback has an invalid " + field + " field. Your work is saved.");
    return v.asText().strip();
  }

  static List<JsonNode> reference(JsonNode root, GeminiEvidence evidence) {
    var items = root.path("items");
    if (!items.isArray() || items.isEmpty() || items.size() > 100)
      throw new IllegalArgumentException(
          "The independent question review was incomplete. No grade was accepted.");
    var ids = new HashSet<String>();
    var result = new ArrayList<JsonNode>();
    for (var item : items) {
      String id = text(item, "question", 300);
      if (id.isBlank() || !ids.add(id))
        throw new IllegalArgumentException("The independent review repeated a question.");
      text(item, "reference_answer", 4000);
      text(item, "expected_expression", 600);
      text(item, "uncertainty", 1000);
      text(item, "topic", 150);
      text(item, "question_text", 4000);
      if (!item.path("sources").isArray() || item.path("sources").isEmpty())
        throw new IllegalArgumentException("A question is missing its source evidence.");
      boolean instruction = false;
      for (var n : item.path("sources")) {
        var source = evidence.source(n);
        if (source.role().equals("answers"))
          throw new IllegalArgumentException("The independent review used student answers.");
        if (source.role().equals("instructions")) instruction = true;
      }
      if (!instruction)
        throw new IllegalArgumentException(
            "A question is missing its original instruction reference.");
      result.add(item);
    }
    return result;
  }

  static String combine(
      JsonNode root, List<JsonNode> references, GeminiEvidence evidence, MathVerifier math)
      throws Exception {
    return combine(root, references, evidence, math, Map.of());
  }

  static String combine(
      JsonNode root,
      List<JsonNode> references,
      GeminiEvidence evidence,
      MathVerifier math,
      Map<String, BigDecimal> allocations)
      throws Exception {
    var raw = root.path("items");
    if (!raw.isArray() || raw.size() != references.size())
      throw new IllegalArgumentException(
          "The AI skipped or added questions. Incomplete feedback was rejected; your work is"
              + " saved.");
    var byId = new LinkedHashMap<String, JsonNode>();
    for (var item : raw) {
      String id = text(item, "question", 300);
      if (byId.put(id, item) != null)
        throw new IllegalArgumentException("The AI repeated a feedback item.");
    }
    var output = AssignmentReview.JSON.createObjectNode();
    output.put("pipeline", PIPELINE);
    output.put(
        "basis",
        evidence.typed("rubric").isBlank() && !evidence.documents.containsKey("rubric")
            ? "instructions"
            : "rubric");
    var items = output.putArray("items");
    int mathFlags = 0;
    for (var reference : references) {
      if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
      String id = text(reference, "question", 300);
      var proposal = byId.remove(id);
      if (proposal == null)
        throw new IllegalArgumentException("The AI skipped an independently identified question.");
      String status = text(proposal, "status", 30);
      if (!Set.of("correct", "partly_correct", "incorrect", "needs_review").contains(status))
        throw new IllegalArgumentException("The AI returned an unsupported result.");
      String proposedStatus = status;
      String explanation = text(proposal, "explanation", 4000),
          improvement = text(proposal, "improvement", 4000);
      var sources = new ArrayList<AssignmentReview.Source>();
      for (var n : reference.path("sources")) sources.add(evidence.source(n));
      if (!proposal.path("answer_sources").isArray())
        throw new IllegalArgumentException("The feedback is missing answer sources.");
      for (var n : proposal.path("answer_sources")) {
        var s = evidence.source(n);
        if (!s.role().equals("answers"))
          throw new IllegalArgumentException("The answer evidence used a different source role.");
        sources.add(s);
      }
      if (sources.size() > 12)
        throw new IllegalArgumentException("The feedback returned too many source references.");
      boolean grounded =
          sources.stream().allMatch(AssignmentReview.Source::textMatched)
              && sources.stream().anyMatch(s -> s.role().equals("answers"));
      var check =
          math.check(
              text(reference, "expected_expression", 600),
              text(proposal, "student_expression", 600));
      String verification =
          switch (check.result()) {
            case "match" ->
                "Local math check: the extracted polynomial expressions agree. This does not verify"
                    + " the PDF transcription, domain, or working.";
            case "mismatch" ->
                "Local math check: the extracted expressions differ. Reference: "
                    + check.expected()
                    + ". Submitted: "
                    + check.actual()
                    + ". Confirm these expressions against the source pages.";
            case "unavailable" -> check.scope();
            default ->
                "No supported local math check for this item. The assessment remains an AI"
                    + " suggestion.";
          };
      boolean readingCheck = !reference.path("uncertainty").asText().isBlank() || !grounded;
      if (readingCheck) {
        status = "needs_review";
        verification =
            "Source reading needs review. A page reference is not proof of accurate reading. "
                + verification;
      }
      if (check.result().equals("mismatch")) {
        mathFlags++;
        status = "needs_review";
        explanation =
            "The local polynomial comparison found different results. The extracted reference"
                + " expands to "
                + check.expected()
                + ", while the extracted answer is "
                + check.actual()
                + ". Check the exact symbols and assumptions on the source pages."
                + " The original AI judgment was withheld because of this disagreement.";
        improvement =
            "Check that your expansion preserves every coefficient, symbol and denominator. Confirm"
                + " any stated assumptions before correcting your answer.";
      }
      var item = items.addObject();
      item.put("question", id);
      item.put("topic", text(reference, "topic", 150));
      item.put("status", status);
      item.put("proposed_status", proposedStatus);
      item.put("reading_check", readingCheck);
      item.put("math_disagreement", check.result().equals("mismatch"));
      item.put("reason", text(proposal, "reason", 150));
      item.put("explanation", explanation);
      item.put("improvement", improvement);
      item.put("verification", verification);
      item.put(
          "answer_excerpt",
          sources.stream()
              .filter(s -> s.role().equals("answers"))
              .map(AssignmentReview.Source::excerpt)
              .findFirst()
              .orElse(""));
      item.put(
          "requirement_excerpt",
          sources.stream()
              .filter(s -> s.role().equals("instructions"))
              .map(AssignmentReview.Source::excerpt)
              .findFirst()
              .orElse(""));
      item.set("sources", AssignmentReview.JSON.valueToTree(sources));
      boolean score =
          output.path("basis").asText().equals("rubric")
              && allocations.containsKey(id)
              && !status.equals("needs_review")
              && !check.result().equals("mismatch");
      BigDecimal earned = number(proposal.get("earned")),
          possible = number(proposal.get("possible"));
      if (!score
          || possible == null
          || (allocations.containsKey(id) && possible.compareTo(allocations.get(id)) != 0)
          || earned == null
          || possible == null
          || earned.signum() < 0
          || possible.signum() <= 0
          || earned.compareTo(possible) > 0) {
        item.putNull("earned");
        item.putNull("possible");
      } else {
        item.put("earned", earned);
        item.put("possible", possible);
      }
    }
    output.put(
        "summary",
        "Reviewed "
            + references.size()
            + " independently identified questions or subparts. "
            + mathFlags
            + " local math disagreement(s). These are study suggestions; check the source evidence"
            + " before saving a mistake.");
    return AssignmentReview.JSON.writeValueAsString(output);
  }

  private static BigDecimal number(JsonNode n) {
    if (n == null || !n.isNumber()) return null;
    var v = n.decimalValue();
    return v.precision() <= 12 && v.scale() <= 4 ? v : null;
  }

  private static String validStatus(JsonNode n, String field) {
    String value = text(n, field, 30);
    if (!Set.of("correct", "partly_correct", "incorrect", "needs_review").contains(value))
      throw new IllegalArgumentException("Invalid feedback suggestion.");
    return value;
  }

  static AssignmentReview parse(JsonNode root, MistakeStore.Assignment assignment) {
    var result = new ArrayList<AssignmentReview.Item>();
    String note = "";
    String basis = text(root, "basis", 40);
    if (!Set.of("rubric", "instructions").contains(basis))
      throw new IllegalArgumentException("Invalid feedback basis.");
    var nodes = root.path("items");
    if (!nodes.isArray() || nodes.isEmpty() || nodes.size() > 100)
      throw new IllegalArgumentException("Incomplete feedback.");
    for (var n : nodes) {
      var sources = new ArrayList<AssignmentReview.Source>();
      if (!n.path("sources").isArray())
        throw new IllegalArgumentException("Missing source evidence.");
      for (var s : n.path("sources"))
        sources.add(
            new AssignmentReview.Source(
                text(s, "role", 30),
                text(s, "token", 100),
                s.path("page").asInt(-1),
                text(s, "excerpt", 2000),
                s.path("textMatched").asBoolean()));
      String status = text(n, "status", 30);
      if (!Set.of("correct", "partly_correct", "incorrect", "needs_review").contains(status))
        throw new IllegalArgumentException("Invalid feedback status.");
      BigDecimal earned = number(n.get("earned")), possible = number(n.get("possible"));
      if (!root.path("pipeline").asText().equals(PIPELINE)
          || !basis.equals("rubric")
          || status.equals("needs_review")
          || sources.stream().anyMatch(s -> !s.textMatched())) {
        earned = null;
        possible = null;
      }
      if (earned == null
          || possible == null
          || earned.signum() < 0
          || possible.signum() <= 0
          || earned.compareTo(possible) > 0) {
        earned = null;
        possible = null;
        note = "An overall score is withheld because some marks or source readings need review.";
      }
      result.add(
          new AssignmentReview.Item(
              text(n, "question", 300),
              text(n, "topic", 150),
              status,
              text(n, "reason", 150),
              text(n, "answer_excerpt", 2000),
              text(n, "requirement_excerpt", 2000),
              text(n, "explanation", 6000),
              text(n, "improvement", 6000),
              earned,
              possible,
              List.copyOf(sources),
              text(n, "verification", 6000),
              n.has("proposed_status") ? validStatus(n, "proposed_status") : status,
              n.path("reading_check").asBoolean(false),
              n.path("math_disagreement").asBoolean(false)));
    }
    if (!basis.equals("rubric"))
      note =
          "No marking rubric or answer key was supplied. Feedback is available without an overall"
              + " grade.";
    var review = new AssignmentReview(text(root, "summary", 6000), basis, result, note);
    if (assignment.maxMarks() != null && review.possible().compareTo(assignment.maxMarks()) != 0)
      review =
          new AssignmentReview(
              review.summary(),
              basis,
              result,
              "The suggested item marks do not add up to the stated total. The overall score is"
                  + " withheld.");
    return review;
  }
}
