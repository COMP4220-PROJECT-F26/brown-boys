package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import java.text.Normalizer;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

/** PDF bytes and local text extraction. Local extraction never calls an AI service. */
final class GeminiEvidence {
  record Document(
      String role, String token, String name, int pages, byte[] pdf, List<String> text) {}

  final MistakeStore.Assignment assignment;
  final Map<String, Document> documents = new LinkedHashMap<>();

  GeminiEvidence(MistakeStore store, MistakeStore.Assignment assignment) throws Exception {
    this.assignment = assignment;
    for (var entry : store.documents().bindings(assignment.id()).entrySet()) {
      var doc = entry.getValue();
      byte[] bytes = store.documents().pdf(doc.token());
      var text = new ArrayList<String>();
      try (var pdf = Loader.loadPDF(bytes)) {
        var stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
          stripper.setStartPage(page);
          stripper.setEndPage(page);
          text.add(stripper.getText(pdf));
        }
      }
      documents.put(
          entry.getKey(),
          new Document(
              entry.getKey(), doc.token(), doc.name(), doc.pages(), bytes, List.copyOf(text)));
    }
  }

  String typed(String role) {
    String value =
        switch (role) {
          case "instructions" -> assignment.instructions();
          case "rubric" -> assignment.rubric();
          case "answers" -> assignment.answers();
          default -> "";
        };
    if (documents.containsKey(role) && value.matches("\\[Attached PDF: .* — all \\d+ pages\\]"))
      return "";
    return value;
  }

  List<Map<String, Object>> parts(boolean includeAnswers) {
    var parts = new ArrayList<Map<String, Object>>();
    for (String role : List.of("instructions", "rubric", "answers")) {
      if (role.equals("answers") && !includeAnswers) continue;
      parts.add(
          Map.of("text", "SOURCE ROLE: " + role + ". Typed material (page 0):\n" + typed(role)));
      var doc = documents.get(role);
      if (doc == null) continue;
      parts.add(
          Map.of(
              "text",
              "SOURCE ROLE: "
                  + role
                  + ". PDF physical pages 1–"
                  + doc.pages()
                  + ". File: "
                  + doc.name()));
      parts.add(
          Map.of(
              "inlineData",
              Map.of(
                  "mimeType",
                  "application/pdf",
                  "data",
                  Base64.getEncoder().encodeToString(doc.pdf()))));
      // Embedded text supplements visual reading. It can be incomplete, so keep the native PDF.
      for (int i = 0; i < doc.text().size(); i++)
        if (!doc.text().get(i).isBlank())
          parts.add(
              Map.of(
                  "text",
                  "LOCAL TEXT for "
                      + role
                      + " PDF page "
                      + (i + 1)
                      + " (check exact symbols against PDF):\n"
                      + doc.text().get(i)));
    }
    return parts;
  }

  AssignmentReview.Source source(JsonNode n) {
    String role = GeminiReview.text(n, "role", 30), kind = GeminiReview.text(n, "kind", 20);
    if (!Set.of("instructions", "rubric", "answers").contains(role)
        || !Set.of("text", "visual").contains(kind))
      throw new IllegalArgumentException("The feedback contains an invalid source role.");
    var p = n.get("page");
    if (p == null || !p.isIntegralNumber() || !p.canConvertToInt())
      throw new IllegalArgumentException("The feedback contains an invalid page number.");
    int page = p.intValue();
    String quote = GeminiReview.text(n, "excerpt", 2000);
    var doc = documents.get(role);
    if (page < 0 || (page > 0 && (doc == null || page > doc.pages())))
      throw new IllegalArgumentException("The feedback cites a PDF page that does not exist.");
    String source = page == 0 ? typed(role) : doc.text().get(page - 1);
    boolean matched =
        kind.equals("text") && !quote.isBlank() && normalize(source).contains(normalize(quote));
    return new AssignmentReview.Source(role, page == 0 ? "" : doc.token(), page, quote, matched);
  }

  static String normalize(String value) {
    return Normalizer.normalize(value, Normalizer.Form.NFKC)
        .replace('\u2212', '-')
        .replaceAll("\\s+", "");
  }
}
