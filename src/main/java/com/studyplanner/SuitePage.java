package com.studyplanner;

import com.sun.net.httpserver.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class SuitePage implements HttpHandler {
  private final SuiteStore store;

  public SuitePage(SuiteStore store) {
    this.store = store;
  }

  public void handle(HttpExchange x) throws IOException {
    try {
      String path = x.getRequestURI().getPath(), method = x.getRequestMethod();
      var pages =
          Map.of(
              "/home",
              new String[] {"Study Planner", "home"},
              "/grades",
              new String[] {"Final Grade What-If Calculator", "grades"},
              "/groups",
              new String[] {"Group Study Time Finder", "groups"},
              "/mock-exams",
              new String[] {"Timed Mock Exam Planner", "mock"},
              "/rescue",
              new String[] {"Study Plan Rescue", "rescue"});
      if (pages.containsKey(path) && method.equals("GET")) {
        var p = pages.get(path);
        send(x, 200, "text/html", AppShell.page(p[0], p[1]));
        return;
      }
      String file =
          Map.of(
                  "/assets/app.css",
                  "app.css",
                  "/assets/app.js",
                  "app.js",
                  "/assets/suite.js",
                  "suite.js")
              .get(path);
      if (file != null && method.equals("GET")) {
        try (var in = getClass().getResourceAsStream("/static/" + file)) {
          if (in == null) throw new IOException("Missing shared interface");
          send(
              x,
              200,
              file.endsWith("css") ? "text/css" : "text/javascript",
              new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        return;
      }
      if (path.equals("/suite/state") && method.equals("GET")) {
        json(x, 200, store.response());
        return;
      }
      if (!Set.of(
              "/suite/action",
              "/suite/grades/preview",
              "/suite/groups/find",
              "/suite/rescue/preview",
              "/suite/rescue/save",
              "/suite/rescue/status")
          .contains(path)) {
        send(x, 404, "text/plain", "Page not found.");
        return;
      }
      if (!method.equals("POST")) {
        send(x, 405, "text/plain", "Use this tool's form.");
        return;
      }
      String origin = x.getRequestHeaders().getFirst("Origin"),
          type = x.getRequestHeaders().getFirst("Content-Type");
      if ("cross-site".equals(x.getRequestHeaders().getFirst("Sec-Fetch-Site"))
          || origin != null && !origin.equals("http://" + x.getRequestHeaders().getFirst("Host"))) {
        json(x, 403, Map.of("error", "Open the form from Study Planner."));
        return;
      }
      if (type == null || !type.split(";")[0].strip().equalsIgnoreCase("application/json"))
        throw new IllegalArgumentException("Use this tool's form.");
      byte[] body = x.getRequestBody().readNBytes(65537);
      if (body.length > 65536)
        throw new IllegalArgumentException("The submitted form is too large.");
      com.fasterxml.jackson.databind.JsonNode data;
      try {
        data = SuiteJson.JSON.readTree(body);
      } catch (Exception e) {
        throw new IllegalArgumentException("The form could not be read.");
      }
      if (data == null || !data.isObject()) throw new IllegalArgumentException("Invalid form.");
      switch (path) {
        case "/suite/action" -> json(x, 200, store.action(data));
        case "/suite/grades/preview" -> json(x, 200, store.gradePreview(data));
        case "/suite/groups/find" -> json(x, 200, store.groupFind(data));
        case "/suite/rescue/preview" -> json(x, 200, store.rescue.preview(data));
        case "/suite/rescue/save" -> {
          store.rescue.save(data);
          json(x, 200, store.response());
        }
        case "/suite/rescue/status" -> {
          store.rescue.status(data);
          json(x, 200, store.response());
        }
      }
    } catch (IllegalArgumentException | IllegalStateException e) {
      json(x, 400, Map.of("error", Objects.toString(e.getMessage(), "Check the form fields.")));
    } catch (Exception e) {
      System.err.println(
          "Study tool request failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
      json(
          x,
          500,
          Map.of(
              "error",
              "The request could not finish. Refresh to check the latest saved work before"
                  + " retrying. Earlier records are preserved."));
    } finally {
      x.close();
    }
  }

  private static void json(HttpExchange x, int status, Object data) throws IOException {
    send(x, status, "application/json", SuiteJson.JSON.writeValueAsString(data));
  }

  private static void send(HttpExchange x, int status, String type, String text)
      throws IOException {
    byte[] b = text.getBytes(StandardCharsets.UTF_8);
    x.getResponseHeaders().set("Content-Type", type + "; charset=UTF-8");
    x.getResponseHeaders().set("Cache-Control", "no-store");
    x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
    x.sendResponseHeaders(status, b.length);
    x.getResponseBody().write(b);
  }
}
