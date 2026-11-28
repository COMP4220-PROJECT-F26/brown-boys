package com.studyplanner;

import com.sun.net.httpserver.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class WorkloadPage implements HttpHandler {
  private final WorkloadStore store;

  public WorkloadPage(WorkloadStore store) {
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
      if (path.equals("/workload/state") && method.equals("GET")) {
        json(x, 200, store.response());
        return;
      }
      if (path.equals("/workload/action")) {
        if (!method.equals("POST")) {
          send(x, 405, "text/plain", "Method not allowed.");
          return;
        }
        String type = x.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.split(";")[0].strip().equalsIgnoreCase("application/json"))
          throw new IllegalArgumentException("Use the assignment form.");
        byte[] body = x.getRequestBody().readNBytes(32769);
        if (body.length > 32768) throw new IllegalArgumentException("The form is too large.");
        com.fasterxml.jackson.databind.JsonNode request;
        try {
          request = AssignmentReview.JSON.readTree(body);
        } catch (Exception e) {
          throw new IllegalArgumentException("The form could not be read.");
        }
        if (request == null || !request.isObject())
          throw new IllegalArgumentException("Invalid form.");
        store.action(request);
        json(x, 200, store.response());
        return;
      }
      String resource =
          Map.of(
                  "/workload",
                  "workload.html",
                  "/workload/",
                  "workload.html",
                  "/workload/app.js",
                  "workload.js",
                  "/workload/style.css",
                  "workload.css")
              .get(path);
      if (resource == null) {
        send(x, 404, "text/plain", "Page not found.");
        return;
      }
      if (!method.equals("GET")) {
        send(x, 405, "text/plain", "Method not allowed.");
        return;
      }
      try (var in = getClass().getResourceAsStream("/static/" + resource)) {
        if (in == null) throw new IOException();
        send(
            x,
            200,
            resource.endsWith("js")
                ? "text/javascript"
                : resource.endsWith("css") ? "text/css" : "text/html",
            new String(in.readAllBytes(), StandardCharsets.UTF_8));
      }
    } catch (IllegalArgumentException e) {
      json(x, 400, Map.of("error", e.getMessage()));
    } catch (Exception e) {
      json(
          x,
          500,
          Map.of(
              "error",
              "The assignment planner could not finish. Reload to check the latest saved state"
                  + " before retrying; your earlier saved records are preserved."));
    } finally {
      x.close();
    }
  }

  private static void json(HttpExchange x, int status, Object o) throws IOException {
    send(x, status, "application/json", AssignmentReview.JSON.writeValueAsString(o));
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
