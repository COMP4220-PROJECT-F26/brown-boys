package com.studyplanner;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class CourseSchedulePage implements HttpHandler {
  private final CourseScheduleStore store;

  public CourseSchedulePage(CourseScheduleStore store) {
    this.store = store;
  }

  public void handle(HttpExchange x) throws IOException {
    try {
      String path = x.getRequestURI().getPath(), method = x.getRequestMethod();
      if (method.equals("POST")) {
        String origin = x.getRequestHeaders().getFirst("Origin"),
            host = x.getRequestHeaders().getFirst("Host");
        if ("cross-site".equals(x.getRequestHeaders().getFirst("Sec-Fetch-Site"))
            || origin != null && !origin.equals("http://" + host)) {
          send(x, 403, "application/json", "{\"error\":\"Open this form from Study Planner.\"}");
          return;
        }
      }
      if (path.equals("/schedule/calendar.pdf")) {
        if (!method.equals("GET")) {
          send(x, 405, "text/plain", "Method not allowed.");
          return;
        }
        try (var input = getClass().getResourceAsStream("/static/schedule-calendar.pdf")) {
          if (input == null) {
            send(
                x,
                404,
                "text/plain",
                "The bundled calendar is missing. Reinstall the schedule update.");
            return;
          }
          byte[] bytes = input.readAllBytes();
          x.getResponseHeaders().set("Content-Type", "application/pdf");
          x.getResponseHeaders()
              .set(
                  "Content-Disposition", "inline; filename=undergraduate_calendar_winter_2027.pdf");
          x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
          x.getResponseHeaders().set("Cache-Control", "private, max-age=3600");
          x.sendResponseHeaders(200, bytes.length);
          x.getResponseBody().write(bytes);
          return;
        }
      }
      if (path.equals("/schedule/transcript")) {
        if (!method.equals("POST")) {
          send(x, 405, "application/json", "{\"error\":\"Method not allowed\"}");
          return;
        }
        var file = AssignmentUpload.read(x);
        if (!file.name().toLowerCase(java.util.Locale.ROOT).endsWith(".pdf"))
          throw new IllegalArgumentException("Choose a transcript PDF.");
        try {
          json(x, 200, CourseTranscript.read(file.bytes(), java.time.LocalDate.now()));
        } catch (IOException error) {
          throw new IllegalArgumentException(
              "The transcript PDF could not be read. Use an unlocked, text-based PDF or move the"
                  + " course cards manually.");
        }
        return;
      }
      if (path.equals("/schedule/state") || path.equals("/schedule/compare")) {
        if (path.endsWith("state") && method.equals("GET")) {
          json(x, 200, store.load());
          return;
        }
        if (!method.equals("POST")) {
          send(x, 405, "application/json", "{\"error\":\"Method not allowed\"}");
          return;
        }
        if (x.getRequestHeaders().getFirst("Content-Type") == null
            || !x.getRequestHeaders()
                .getFirst("Content-Type")
                .split(";")[0]
                .strip()
                .equalsIgnoreCase("application/json"))
          throw new IllegalArgumentException("Send JSON schedule data.");
        byte[] bytes = x.getRequestBody().readNBytes(262145);
        if (bytes.length > 262144)
          throw new IllegalArgumentException(
              "Schedule data exceeds 256 KB. Remove unused options.");
        var raw = AssignmentReview.JSON.readTree(bytes);
        if (!(raw instanceof ObjectNode state))
          throw new IllegalArgumentException("Invalid schedule data.");
        if (path.endsWith("compare")) json(x, 200, CourseSchedule.solve(state));
        else {
          store.save(state);
          json(x, 200, state);
        }
        return;
      }
      var resources =
          Map.of(
              "/schedule",
              "schedule.html",
              "/schedule/",
              "schedule.html",
              "/schedule/style.css",
              "schedule.css",
              "/schedule/app.js",
              "schedule.js",
              "/schedule/catalog.json",
              "schedule-catalog.json");
      String file = resources.get(path);
      if (file == null) {
        send(x, 404, "text/plain", "Page not found.");
        return;
      }
      if (!method.equals("GET")) {
        send(x, 405, "text/plain", "Method not allowed.");
        return;
      }
      try (var input = getClass().getResourceAsStream("/static/" + file)) {
        if (input == null) throw new IOException("Missing schedule resource");
        String type =
            file.endsWith(".css")
                ? "text/css"
                : file.endsWith(".js")
                    ? "text/javascript"
                    : file.endsWith(".json") ? "application/json" : "text/html";
        send(x, 200, type, new String(input.readAllBytes(), StandardCharsets.UTF_8));
      }
    } catch (IllegalArgumentException e) {
      json(x, 400, Map.of("error", e.getMessage()));
    } catch (Exception e) {
      json(
          x,
          500,
          Map.of(
              "error",
              "The schedule could not be loaded or saved. Your last saved data is unchanged. Keep"
                  + " the Server tab running."));
    } finally {
      x.close();
    }
  }

  private static void json(HttpExchange x, int status, Object value) throws IOException {
    send(x, status, "application/json", AssignmentReview.JSON.writeValueAsString(value));
  }

  private static void send(HttpExchange x, int status, String type, String text)
      throws IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    x.getResponseHeaders().set("Content-Type", type + "; charset=UTF-8");
    x.getResponseHeaders().set("Cache-Control", "no-store");
    x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
    x.sendResponseHeaders(status, bytes.length);
    x.getResponseBody().write(bytes);
  }
}
