package com.studyplanner;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

public final class PlanPage implements HttpHandler {

    private final PlanningService service;
    private final AppView view;

    public PlanPage(PlanningService service, AppView view) {
        this.service = service;
        this.view = view;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            boolean completing = "/plan/complete".equals(path);

            if (!completing && !"/plan".equals(path)) {
                send(exchange, 404, "text/plain", "Page not found.");
                return;
            }

            if (!completing && "GET".equals(exchange.getRequestMethod())) {
                redirect(exchange);
                return;
            }

            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set(
                        "Allow", completing ? "POST" : "GET, POST");
                send(exchange, 405, "text/plain", "Method not allowed.");
                return;
            }

            try {
                if (completing) {
                    service.complete(readSessionId(exchange));
                } else {
                    service.generate();
                }
                redirect(exchange, completing ? "completed" : "plan");
            } catch (IllegalArgumentException exception) {
                send(exchange, 400, "text/html",
                        view.planError(exception.getMessage()));
            }
        } catch (SQLException exception) {
            exception.printStackTrace();
            send(exchange, 500, "text/plain",
                    "The plan could not be saved. Please try again.");
        } finally {
            exchange.close();
        }
    }

    private static long readSessionId(HttpExchange exchange) throws IOException {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");

        if (type == null || !type.split(";", 2)[0].strip()
                .equalsIgnoreCase("application/x-www-form-urlencoded")) {
            throw new IllegalArgumentException("Please use the session button.");
        }

        byte[] bytes = exchange.getRequestBody().readNBytes(8193);
        if (bytes.length > 8192) {
            throw new IllegalArgumentException("The submitted form is too large.");
        }

        String id = null;

        for (String pair : new String(bytes, StandardCharsets.UTF_8).split("&", -1)) {
            if (pair.isEmpty()) continue;

            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);

            if (!"id".equals(key) || id != null || parts.length != 2) {
                throw new IllegalArgumentException(
                        "Invalid session form. Refresh the page.");
            }

            id = URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
        }

        try {
            long result = Long.parseLong(id == null ? "" : id);
            if (result <= 0) throw new NumberFormatException();
            return result;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "Please select a valid study session.");
        }
    }

    private static void redirect(HttpExchange exchange) throws IOException {
        redirect(exchange, "");
    }

    private static void redirect(HttpExchange exchange, String saved) throws IOException {
        exchange.getResponseHeaders().set("Location", saved.isEmpty()
                ? "/#study-plan" : "/?saved=" + saved + "#study-plan");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(303, -1);
    }

    private static void send(
            HttpExchange exchange, int status, String type, String text)
            throws IOException {

        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", type + "; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
