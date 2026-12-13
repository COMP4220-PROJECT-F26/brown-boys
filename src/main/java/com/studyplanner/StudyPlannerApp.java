package com.studyplanner;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;

public class StudyPlannerApp {

  private static final Clock CLOCK = Clock.systemDefaultZone();
  private static ExamRepository repository;
  private static TopicRepository topicRepository;
  private static AvailabilityRepository availabilityRepository;
  private static PlanRepository planRepository;
  private static AppView view;
  private static String pageTemplate;

  public static void main(String[] args) throws IOException, SQLException {
    try (InputStream input = StudyPlannerApp.class.getResourceAsStream("/static/index.html")) {
      if (input == null) {
        throw new IOException("Cannot find the homepage.");
      }
      pageTemplate = new String(input.readAllBytes(), StandardCharsets.UTF_8);
    }

    repository = new ExamRepository(Path.of("study-planner.db"));
    topicRepository = new TopicRepository(Path.of("study-planner.db"));
    availabilityRepository = new AvailabilityRepository(Path.of("study-planner.db"));
    planRepository = new PlanRepository(Path.of("study-planner.db"));
    view = new AppView(repository, topicRepository, availabilityRepository, planRepository, CLOCK);

    HttpServer server;
    try {
      server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
    } catch (BindException occupied) {
      System.err.println("Port 8080 is already in use. Stop the previous Study Planner server, then start this copy again.");
      System.exit(1);
      return;
    }

    server.createContext("/", StudyPlannerApp::handle);
    var suite = new SuitePage(new SuiteStore(Path.of("study-planner.db"), CLOCK));
    for (String path :
        java.util.List.of(
            "/home", "/grades", "/groups", "/mock-exams", "/rescue", "/suite", "/assets"))
      server.createContext(path, suite);

    server.createContext(
        "/study-time",
        new StudyTimeSetup(
            Path.of("study-planner.db"),
            repository,
            topicRepository,
            availabilityRepository,
            planRepository,
            CLOCK));
    server.createContext(
        "/workload", new WorkloadPage(new WorkloadStore(Path.of("study-planner.db"), CLOCK)));
    server.createContext(
        "/schedule", new CourseSchedulePage(new CourseScheduleStore(Path.of("study-planner.db"))));
    server.createContext("/topics", new TopicPage(repository, topicRepository, view));

    var mistakes = new MistakeStore(Path.of("study-planner.db"));
    mistakes.recoverInterrupted();
    var grading = new GradingCoordinator(mistakes, new GeminiGrader(mistakes), CLOCK);
    server.createContext("/mistakes", new MistakePage(mistakes, grading, CLOCK));
    Runtime.getRuntime().addShutdownHook(new Thread(grading::close));

    Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));

    server.createContext("/availability", new AvailabilityPage(availabilityRepository, view));

    server.createContext(
        "/plan",
        new PlanPage(
            new PlanningService(
                repository, topicRepository, availabilityRepository, planRepository, CLOCK),
            view));

    server.start();

    System.out.println("Study Planner: http://127.0.0.1:8080/home");
    System.out.println("Database: " + Path.of("study-planner.db").toAbsolutePath());
    System.out.println("Press Control+C to stop.");
    if (java.util.Arrays.asList(args).contains("--open-browser")) {
      openBrowser();
    }
  }

  private static void openBrowser() {
    if (!Desktop.isDesktopSupported()) return;
    try {
      Desktop desktop = Desktop.getDesktop();
      if (desktop.isSupported(Desktop.Action.BROWSE)) {
        desktop.browse(URI.create("http://127.0.0.1:8080/home"));
      }
    } catch (IOException | UnsupportedOperationException e) {
      System.out.println("Open http://127.0.0.1:8080/home in your browser.");
    }
  }

  private static void handle(HttpExchange exchange) throws IOException {
    try {
      if (!HttpSupport.allowLocalPost(exchange)) return;
      String path = exchange.getRequestURI().getPath();
      String method = exchange.getRequestMethod();

      if ("/".equals(path)) {
        if (!"GET".equals(method)) {
          rejectMethod(exchange, "GET");
          return;
        }

        showPage(exchange, 200, "");
      } else if ("/exams".equals(path)
          || "/exams/update".equals(path)
          || "/exams/delete".equals(path)) {

        if (!"POST".equals(method)) {
          rejectMethod(exchange, "POST");
          return;
        }

        changeExam(exchange, path);
      } else {
        send(exchange, 404, "text/plain", "Page not found.");
      }
    } catch (SQLException exception) {
      exception.printStackTrace();
      send(exchange, 500, "text/plain", "The database could not be accessed. Please try again.");
    } finally {
      exchange.close();
    }
  }

  private static void changeExam(HttpExchange exchange, String action)
      throws IOException, SQLException {

    String contentType = exchange.getRequestHeaders().getFirst("Content-Type");

    if (contentType == null
        || !contentType
            .split(";")[0]
            .trim()
            .equalsIgnoreCase("application/x-www-form-urlencoded")) {
      send(exchange, 415, "text/plain", "Unsupported form format.");
      return;
    }

    byte[] body = exchange.getRequestBody().readNBytes(8193);

    if (body.length > 8192) {
      send(exchange, 413, "text/plain", "The form is too large.");
      return;
    }

    Map<String, String> fields;

    try {
      fields = readForm(new String(body, StandardCharsets.UTF_8));
    } catch (IllegalArgumentException exception) {
      showPage(exchange, 400, "The form could not be read. Try again.");
      return;
    }

    String destination = "/?saved=exam#exams";
    try {
      if ("/exams/delete".equals(action)) {
        destination = "/?saved=exam-deleted#exams";
        long id = selectedId(fields);

        if (!repository.delete(id)) {
          showExamError(exchange, 404, "That exam no longer exists.", fields);
          return;
        }
      } else {
        LocalDate date = LocalDate.parse(fields.getOrDefault("examDate", ""));

        Exam exam = new Exam(fields.get("name"), date, CLOCK);

        if ("/exams/update".equals(action)) {
          long id = selectedId(fields);

          if (!repository.update(id, exam)) {
            showExamError(exchange, 404, "That exam no longer exists.", fields);
            return;
          }
        } else {
          long id = repository.save(exam);
          destination = "/?saved=exam#topics-exam-" + id;
        }
      }
    } catch (DateTimeParseException exception) {
      showExamError(exchange, 400, "Please choose a valid exam date.", fields);
      return;
    } catch (IllegalArgumentException exception) {
      showExamError(exchange, 400, exception.getMessage(), fields);
      return;
    }

    exchange.getResponseHeaders().set("Location", destination);
    exchange.sendResponseHeaders(303, -1);
  }

  private static void showExamError(
      HttpExchange exchange, int status, String error, Map<String, String> fields)
      throws IOException, SQLException {
    send(exchange, status, "text/html", view.examError(error, fields));
  }

  private static long selectedId(Map<String, String> fields) {
    try {
      long id = Long.parseLong(fields.getOrDefault("id", ""));

      if (id > 0) {
        return id;
      }
    } catch (NumberFormatException ignored) {
      // Show the same clear message for all invalid IDs.
    }

    throw new IllegalArgumentException("Please choose a valid exam.");
  }

  private static Map<String, String> readForm(String body) {
    Map<String, String> fields = new HashMap<>();

    for (String pair : body.split("&")) {
      String[] parts = pair.split("=", 2);

      if (parts.length != 2) {
        throw new IllegalArgumentException("Invalid form.");
      }

      String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
      String value = URLDecoder.decode(parts[1], StandardCharsets.UTF_8);

      if (fields.putIfAbsent(key, value) != null) {
        throw new IllegalArgumentException("Repeated form field.");
      }
    }

    return fields;
  }

  private static void showPage(HttpExchange exchange, int status, String error)
      throws IOException, SQLException {

    send(exchange, status, "text/html", view.examError(error));
  }

  private static String escape(String value) {
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;");
  }

  private static void rejectMethod(HttpExchange exchange, String allowed) throws IOException {
    exchange.getResponseHeaders().set("Allow", allowed);
    send(exchange, 405, "text/plain", "Method not allowed.");
  }

  private static void send(HttpExchange exchange, int status, String type, String text)
      throws IOException {
    HttpSupport.send(exchange, status, type, text, "exams");
  }
}
