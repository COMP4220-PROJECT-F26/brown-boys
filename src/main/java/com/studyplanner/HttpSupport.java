package com.studyplanner;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Shared response headers and the same local-origin policy for every existing web tool. */
public final class HttpSupport {
  private HttpSupport() {}

  public static boolean allowLocalPost(HttpExchange x) throws IOException {
    if (!x.getRequestMethod().equals("POST")) return true;
    String origin = x.getRequestHeaders().getFirst("Origin");
    if ("cross-site".equals(x.getRequestHeaders().getFirst("Sec-Fetch-Site"))
        || origin != null && !origin.equals("http://" + x.getRequestHeaders().getFirst("Host"))) {
      send(x, 403, "text/plain", "Open this form from Study Planner.", "");
      return false;
    }
    return true;
  }

  public static void send(HttpExchange x, int status, String type, String text, String feature)
      throws IOException {
    if (type.equals("text/html") && !feature.isBlank()) text = AppShell.wrap(text, feature);
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    x.getResponseHeaders().set("Content-Type", type + "; charset=UTF-8");
    x.getResponseHeaders().set("Cache-Control", "no-store");
    x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
    x.sendResponseHeaders(status, bytes.length);
    x.getResponseBody().write(bytes);
  }
}
