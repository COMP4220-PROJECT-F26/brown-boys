package com.studyplanner;

import com.sun.net.httpserver.*;
import java.io.*;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.util.*;

public final class MistakePage implements HttpHandler {
  private final MistakeStore store;
  private final GradingCoordinator grading;
  private final Clock clock;

  public MistakePage(MistakeStore store, GradingCoordinator grading, Clock clock) {
    this.store = store;
    this.grading = grading;
    this.clock = clock;
  }

  @Override
  public void handle(HttpExchange exchange) throws IOException {
    long id = 0;
    int step = 1;
    Map<String, List<String>> fields = Map.of();
    try {
      String path = exchange.getRequestURI().getPath();
      String method = exchange.getRequestMethod();
      if ("POST".equals(method)) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        String host = exchange.getRequestHeaders().getFirst("Host");
        if ("cross-site".equals(exchange.getRequestHeaders().getFirst("Sec-Fetch-Site"))
            || (origin != null && !origin.equals("http://" + host))) {
          send(exchange, 403, "text/plain", "Open this form from the Study Planner website.");
          return;
        }
      }
      if ("/mistakes/import".equals(path)) {
        if (!"POST".equals(method)) {
          method(exchange, "POST");
          return;
        }
        try {
          var file = AssignmentUpload.read(exchange);
          if (file.name().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            var document = store.documents().importPdf(file.name(), file.bytes(), clock.instant());
            json(
                exchange,
                200,
                Map.of(
                    "text",
                    "[Attached PDF: " + document.name() + " — all " + document.pages() + " pages]",
                    "warning",
                    "Every page is preserved, including diagrams. Gemini will receive the complete"
                        + " PDF when you click Check my work.",
                    "document",
                    document));
          } else {
            var extracted = AssignmentFiles.extract(file.name(), file.bytes());
            json(exchange, 200, Map.of("text", extracted.text(), "warning", extracted.warning()));
          }
        } catch (IllegalArgumentException | IOException e) {
          json(
              exchange,
              400,
              Map.of(
                  "error",
                  e.getMessage() == null ? "The file could not be read." : e.getMessage()));
        }
        return;
      }
      if ("/mistakes/page".equals(path)) {
        if (!"GET".equals(method)) {
          method(exchange, "GET");
          return;
        }
        var query = parse(exchange.getRequestURI().getRawQuery());
        String token = one(query, "document", "");
        long page = positive(one(query, "page", ""));
        if (page > 10) throw new IllegalArgumentException("Choose a valid PDF page.");
        byte[] image = store.documents().image(token, (int) page);
        exchange.getResponseHeaders().set("Content-Type", "image/jpeg");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, image.length);
        exchange.getResponseBody().write(image);
        return;
      }
      if ("/mistakes/status".equals(path)) {
        if (!"GET".equals(method)) {
          method(exchange, "GET");
          return;
        }
        var query = parse(exchange.getRequestURI().getRawQuery());
        id = positive(one(query, "id", ""));
        var assignment =
            store
                .find(id)
                .orElseThrow(
                    () -> new IllegalArgumentException("That assignment no longer exists."));
        json(
            exchange, 200, Map.of("status", assignment.status(), "progress", grading.progress(id)));
        return;
      }
      if (!"/mistakes".equals(path)) {
        send(exchange, 404, "text/plain", "Page not found.");
        return;
      }
      if ("GET".equals(method)) {
        fields = parse(exchange.getRequestURI().getRawQuery());
        String selected = one(fields, "id", "");
        id = selected.isEmpty() || selected.equals("0") ? 0 : positive(selected);
        step = step(one(fields, "step", "1"));
        render(exchange, 200, id, step, "", Map.of());
        return;
      }
      if (!"POST".equals(method)) {
        method(exchange, "GET, POST");
        return;
      }
      String type = exchange.getRequestHeaders().getFirst("Content-Type");
      if (type == null
          || !type.split(";", 2)[0].strip().equalsIgnoreCase("application/x-www-form-urlencoded"))
        throw new IllegalArgumentException("The form could not be read.");
      byte[] body = exchange.getRequestBody().readNBytes(262145);
      if (body.length > 262144)
        throw new IllegalArgumentException("This form is too large. Check a smaller section.");
      fields = parse(new String(body, StandardCharsets.UTF_8));
      String rawId = one(fields, "id", "");
      id = rawId.isEmpty() || rawId.equals("0") ? 0 : positive(rawId);
      String action = one(fields, "action", "");
      step =
          switch (action) {
            case "saveAnswers" -> 2;
            case "grade", "cancelGrade", "saveMistakes" -> 3;
            case "retry" -> 4;
            default -> 1;
          };
      switch (action) {
        case "saveInstructions" -> {
          var previous = id == 0 ? null : required(id);
          String marks = one(fields, "maxMarks", "").strip();
          BigDecimal maximum;
          try {
            maximum = marks.isEmpty() ? null : new BigDecimal(marks);
          } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                "Enter valid total marks, or leave that field blank.");
          }
          id =
              store.save(
                  id,
                  one(fields, "title", ""),
                  pdfText(fields, "instructions", one(fields, "instructions", ""), id),
                  one(fields, "rubric", ""),
                  previous == null ? "" : previous.answers(),
                  maximum,
                  clock.instant(),
                  documentChanges(fields, "instructions", "rubric"));
          redirect(exchange, id, 2, "assignment");
        }
        case "saveAnswers" -> {
          var previous = required(id);
          String answers = pdfText(fields, "answers", one(fields, "answers", ""), id);
          if (answers.isBlank())
            throw new IllegalArgumentException("Upload or type your answers before continuing.");
          store.save(
              id,
              previous.title(),
              previous.instructions(),
              previous.rubric(),
              answers,
              previous.maxMarks(),
              clock.instant(),
              documentChanges(fields, "answers"));
          redirect(exchange, id, 3, "answers");
        }
        case "grade" -> {
          required(id);
          store.reviewSettings(
              id, one(fields, "expectedQuestions", ""), one(fields, "questionMarks", ""));
          grading.start(id, "yes".equals(one(fields, "reread", "")));
          redirect(exchange, id, 3, "");
        }
        case "cancelGrade" -> {
          required(id);
          grading.cancel(id);
          redirect(exchange, id, 3, "");
        }
        case "saveMistakes" -> {
          var assignment = required(id);
          if (!MistakeStore.reviewKey(assignment.feedback()).equals(one(fields, "reviewKey", "")))
            throw new IllegalArgumentException(
                "The feedback changed. Refresh before choosing which mistakes to save.");
          var review = AssignmentReview.parse(assignment.feedback(), assignment);
          var indices = new ArrayList<Integer>();
          for (String value : fields.getOrDefault("item", List.of())) {
            try {
              indices.add(Integer.parseInt(value));
            } catch (NumberFormatException e) {
              throw new IllegalArgumentException("Choose valid feedback items.");
            }
          }
          if (indices.isEmpty())
            throw new IllegalArgumentException("Select at least one practice item to save.");
          var corrections = new HashMap<Integer, AssignmentReview.Item>();
          for (int i : indices) {
            if (i < 0 || i >= review.items().size())
              throw new IllegalArgumentException("Choose valid feedback items.");
            var original = review.items().get(i);
            if (fields.containsKey("question_" + i))
              corrections.put(
                  i,
                  new AssignmentReview.Item(
                      corrected(fields, "question_" + i, 300),
                      corrected(fields, "topic_" + i, 150),
                      original.status(),
                      corrected(fields, "reason_" + i, 150),
                      original.answerExcerpt(),
                      original.requirementExcerpt(),
                      corrected(fields, "explanation_" + i, 4000),
                      corrected(fields, "improvement_" + i, 4000),
                      original.earned(),
                      original.possible()));
          }
          store.saveMistakes(assignment, review, indices, corrections, clock.instant());
          redirect(exchange, id, 4, "mistakes");
        }
        case "retry" -> {
          store.retry(
              positive(one(fields, "mistakeId", "")),
              one(fields, "retryAnswer", ""),
              one(fields, "result", ""),
              clock.instant());
          redirect(exchange, id, 4, "retry");
        }
        default -> throw new IllegalArgumentException("The requested change is not supported.");
      }
    } catch (IllegalArgumentException e) {
      if (exchange.getRequestURI().getPath().endsWith("/status"))
        json(exchange, 400, Map.of("error", e.getMessage()));
      else
        try {
          render(exchange, 400, id, step, e.getMessage(), fields);
        } catch (SQLException renderFailure) {
          send(exchange, 500, "text/plain", "Saved work could not be loaded. Try again.");
        }
    } catch (SQLException e) {
      send(exchange, 500, "text/plain", "Your saved work could not be accessed. Try again.");
    } finally {
      exchange.close();
    }
  }

  private String pdfText(Map<String, List<String>> fields, String role, String text, long id)
      throws SQLException {
    if (!text.isBlank()) return text;
    String token = one(fields, role + "Document", "");
    if (!fields.containsKey(role + "Document")) {
      var current = store.documents().bindings(id).get(role);
      if (current != null) token = current.token();
    }
    if (!token.isEmpty()) {
      var doc =
          store
              .documents()
              .find(token)
              .orElseThrow(() ->
                  new IllegalArgumentException("That PDF could not be found. Upload it again."));
      return "[Attached PDF: " + doc.name() + " — all " + doc.pages() + " pages]";
    }
    return text;
  }

  private static Map<String, String> documentChanges(
      Map<String, List<String>> fields, String... roles) {
    var changes = new LinkedHashMap<String, String>();
    for (String role : roles)
      if (fields.containsKey(role + "Document"))
        changes.put(role, one(fields, role + "Document", ""));
    return changes;
  }

  private MistakeStore.Assignment required(long id) throws SQLException {
    return store
        .find(id)
        .orElseThrow(() ->
            new IllegalArgumentException(
                "Save the assignment instructions first, or choose a saved assignment."));
  }

  private void render(
      HttpExchange exchange,
      int status,
      long id,
      int step,
      String error,
      Map<String, List<String>> fields)
      throws IOException, SQLException {
    send(
        exchange,
        status,
        "text/html",
        MistakeView.render(store, grading.configured(), id, step, error, fields));
  }

  private static String corrected(Map<String, List<String>> fields, String name, int limit) {
    String value = one(fields, name, "").strip();
    if (value.isEmpty() || value.length() > limit)
      throw new IllegalArgumentException(
          "Enter a non-empty "
              + name.replaceAll("_\\d+$", "")
              + " within "
              + limit
              + " characters.");
    return value;
  }

  static Map<String, List<String>> parse(String body) {
    var map = new LinkedHashMap<String, List<String>>();
    if (body == null || body.isEmpty()) return map;
    for (String pair : body.split("&", -1)) {
      var p = pair.split("=", 2);
      if (p.length != 2) throw new IllegalArgumentException("The form could not be read.");
      String name = URLDecoder.decode(p[0], StandardCharsets.UTF_8),
          value = URLDecoder.decode(p[1], StandardCharsets.UTF_8);
      if (map.containsKey(name) && !name.equals("item"))
        throw new IllegalArgumentException("The form contains a repeated field.");
      map.computeIfAbsent(name, k -> new ArrayList<>()).add(value);
    }
    return map;
  }

  static String one(Map<String, List<String>> fields, String name, String fallback) {
    var values = fields.get(name);
    return values == null || values.isEmpty() ? fallback : values.get(0);
  }

  private static long positive(String value) {
    try {
      long id = Long.parseLong(value);
      if (id > 0) return id;
    } catch (NumberFormatException ignored) {
    }
    throw new IllegalArgumentException("Choose a valid saved item.");
  }

  private static int step(String value) {
    try {
      int number = Integer.parseInt(value);
      if (number >= 1 && number <= 4) return number;
    } catch (NumberFormatException ignored) {
    }
    return 1;
  }

  private static void redirect(HttpExchange e, long id, int step, String saved) throws IOException {
    e.getResponseHeaders()
        .set(
            "Location",
            "/mistakes?id=" + id + "&step=" + step + (saved.isEmpty() ? "" : "&saved=" + saved));
    e.getResponseHeaders().set("Cache-Control", "no-store");
    e.sendResponseHeaders(303, -1);
  }

  private static void method(HttpExchange e, String allowed) throws IOException {
    e.getResponseHeaders().set("Allow", allowed);
    send(e, 405, "text/plain", "Method not allowed.");
  }

  private static void json(HttpExchange e, int status, Object data) throws IOException {
    send(e, status, "application/json", AssignmentReview.JSON.writeValueAsString(data));
  }

  private static void send(HttpExchange e, int status, String type, String text)
      throws IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    e.getResponseHeaders().set("Content-Type", type + "; charset=UTF-8");
    e.getResponseHeaders().set("Cache-Control", "no-store");
    e.sendResponseHeaders(status, bytes.length);
    e.getResponseBody().write(bytes);
  }
}
