package com.studyplanner;

import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

/** Local preview of UWindsor text-table transcripts. Never stores the uploaded PDF. */
public final class CourseTranscript {
  public record Item(
      String code,
      String name,
      String status,
      String reason,
      List<String> terms,
      List<Integer> pages) {}

  public record Preview(List<Item> items, int pages, String note) {}

  private record Attempt(
      String original,
      String code,
      String name,
      String term,
      double earned,
      String grade,
      int page,
      String flags) {}

  private static final Pattern TERM = Pattern.compile("^(?:[FWS])20\\d{2}$");
  private static final Pattern ROW =
      Pattern.compile(
          "^([A-Z]{3,4})\\s*-?\\s*(\\d{4}[A-Z]?)\\s+(.+?)\\s+(\\d+\\.\\d{3})\\s+(\\d+\\.\\d{3})(?:\\s+([A-Za-z+\\-]+|\\d{1,3}(?:\\.\\d+)?))?\\s*$");

  static Preview parsePages(List<String> pages, LocalDate today) {
    var attempts = new LinkedHashMap<String, List<Attempt>>();
    String term = "";
    int unread = 0;
    for (int p = 0; p < pages.size(); p++) {
      var lines = pages.get(p).split("\\R");
      for (int i = 0; i < lines.length; i++) {
        String line = lines[i].strip().replace('\u00a0', ' ');
        if (TERM.matcher(line).matches()) {
          term = line;
          continue;
        }
        var m = ROW.matcher(line);
        if (!m.matches()) {
          if (line.matches("^[A-Z]{3,4}\\s+\\d{4}[A-Z]?\\s+.*")) unread++;
          continue;
        }
        String original = m.group(1) + "-" + m.group(2),
            code = m.group(1) + "-" + m.group(2).substring(0, 4);
        String flags = "";
        for (int j = i + 1; j < Math.min(i + 4, lines.length); j++) {
          if (ROW.matcher(lines[j].strip()).matches()) break;
          flags += " " + lines[j];
        }
        attempts
            .computeIfAbsent(code, k -> new ArrayList<>())
            .add(
                new Attempt(
                    original,
                    code,
                    m.group(3).strip(),
                    term,
                    Double.parseDouble(m.group(5)),
                    m.group(6) == null ? "" : m.group(6),
                    p + 1,
                    flags));
      }
    }
    if (attempts.isEmpty())
      throw new IllegalArgumentException(
          "No supported course table was found. Use a text-based UWindsor transcript with Course,"
              + " Attempted, Earned and Grade columns. Scanned PDFs are not read automatically; use"
              + " the course cards instead.");
    var result = new ArrayList<Item>();
    for (var list : attempts.values()) {
      Attempt last = list.getLast();
      boolean suffix = list.stream().anyMatch(a -> !a.original.equals(a.code));
      boolean project = last.code.equals("COMP-4990");
      boolean completed =
          list.stream()
              .anyMatch(a ->
                  a.earned > 0
                      && (project
                          ? a.earned >= 6
                              && (a.original.equals(a.code) || a.original.equals("COMP-4990B"))
                          : !suffix)
                      && !a.grade.matches("(?i)IP|INC|W|F|WD|AUD|NR"));
      boolean current =
          list.stream()
              .anyMatch(a ->
                  a.earned == 0
                      && (a.grade.isEmpty() || a.grade.equalsIgnoreCase("IP"))
                      && current(a.term, today));
      String status, reason;
      if (completed) {
        status = "completed";
        reason =
            "Earned credit is recorded. Repeated attempts are grouped once; this does not confirm"
                + " degree applicability.";
        if (list.size() > 1) reason += " Review the combined attempts before applying.";
      } else if (suffix) {
        status = "review";
        reason =
            "A suffixed or multi-part course needs review. An unfinished project part alone does"
                + " not complete the full course.";
      } else if (current) {
        status = "inProgress";
        reason =
            "This term has no final grade (or explicitly shows IP) and no earned credit. Confirm it"
                + " is still in progress.";
      } else if (list.stream()
          .allMatch(a -> a.earned == 0 && !a.grade.isBlank() && !a.grade.equalsIgnoreCase("IP"))) {
        status = "notCompleted";
        reason =
            "No earned credit was found for these graded/withdrawn attempts. Existing categories"
                + " will not be removed automatically.";
      } else {
        status = "review";
        reason =
            "No completed credit was established. This may be a future registration, an old"
                + " unfinished attempt or an ungraded record. Choose a category yourself.";
      }
      var terms =
          list.stream().map(a -> a.term.isEmpty() ? "Term unclear" : a.term).distinct().toList();
      var refs = list.stream().map(Attempt::page).distinct().toList();
      result.add(new Item(last.code, last.name, status, reason, terms, refs));
    }
    String note =
        "Review every proposed category before applying. Credit earned is not a degree audit. The"
            + " PDF is processed locally and is not stored or sent to an AI service.";
    if (unread > 0)
      note +=
          " "
              + unread
              + " possible course row(s) could not be read; check the original for missing"
              + " entries.";
    return new Preview(List.copyOf(result), pages.size(), note);
  }

  static boolean current(String term, LocalDate today) {
    String season = today.getMonthValue() <= 4 ? "W" : today.getMonthValue() <= 8 ? "S" : "F";
    return term.equals(season + today.getYear());
  }

  public static Preview read(byte[] bytes, LocalDate today) throws IOException {
    if (bytes.length > 5 * 1024 * 1024)
      throw new IllegalArgumentException("Choose a transcript PDF up to 5 MB.");
    try (var document = Loader.loadPDF(bytes)) {

      if (document.getNumberOfPages() > 30)
        throw new IllegalArgumentException("Use a transcript with up to 30 pages.");
      var stripper = new PDFTextStripper();
      stripper.setSortByPosition(true);
      var pages = new ArrayList<String>();
      int chars = 0;
      for (int i = 1; i <= document.getNumberOfPages(); i++) {
        stripper.setStartPage(i);
        stripper.setEndPage(i);
        String text = stripper.getText(document);
        chars += text.length();
        if (chars > 250000)
          throw new IllegalArgumentException("Transcript text exceeds the local import limit.");
        pages.add(text);
      }
      return parsePages(pages, today);
    }
  }
}
