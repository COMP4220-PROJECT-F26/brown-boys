package com.studyplanner;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

public final class TopicPage implements HttpHandler {


    private final ExamRepository exams;
    private final TopicRepository topics;
    private final AppView view;

    public TopicPage(
            ExamRepository exams, TopicRepository topics, AppView view) {
        this.exams = exams;
        this.topics = topics;
        this.view = view;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"/topics".equals(exchange.getRequestURI().getPath())) {
                send(exchange, 404, "text/plain", "Page not found.");
                return;
            }

            String method = exchange.getRequestMethod();

            if (!"GET".equals(method) && !"POST".equals(method)) {
                exchange.getResponseHeaders().set("Allow", "GET, POST");
                send(exchange, 405, "text/plain", "Method not allowed.");
                return;
            }

            Map<String, String> fields = readFields(exchange);
            long examId = positiveId(fields.get("examId"));

            var exam = exams.findAll().stream()
                    .filter(item -> item.id() == examId)
                    .findFirst().orElse(null);

            if (exam == null) {
                send(exchange, 404, "text/plain",
                        "That exam no longer exists. Return to the homepage.");
                return;
            }

            if ("POST".equals(method)) {
                changeTopic(exchange, exam, fields);
                return;
            }

            exchange.getResponseHeaders().set("Location", "/#topics-exam-" + examId);
            exchange.sendResponseHeaders(303, -1);
        } catch (IllegalArgumentException exception) {
            send(exchange, 400, "text/plain",
                    "The request could not be read. Open Topics from the homepage.");
        } catch (SQLException exception) {
            exception.printStackTrace();
            send(exchange, 500, "text/plain",
                    "The database could not be accessed. Please try again.");
        } finally {
            exchange.close();
        }
    }


    private void changeTopic(
            HttpExchange exchange,
            ExamRepository.SavedExam exam,
            Map<String, String> fields) throws IOException, SQLException {

        String action = fields.getOrDefault("action", "add");

        if (!"add".equals(action)
                && !"update".equals(action)
                && !"delete".equals(action)) {
            render(exchange, exam, 400,
                    "The requested change is not supported.", Map.of());
            return;
        }

        long topicId = 0;

        if (!"add".equals(action)) {
            try {
                topicId = positiveId(fields.get("topicId"));
            } catch (IllegalArgumentException exception) {
                render(exchange, exam, 400,
                        "Please select a valid topic.", Map.of());
                return;
            }
        }

        if ("delete".equals(action)) {
            if (!topics.delete(topicId, exam.id())) {
                render(exchange, exam, 404,
                        "That topic no longer exists under this exam.", Map.of());
                return;
            }
        } else {
            Topic topic;

            try {
                int confidence = Integer.parseInt(
                        fields.getOrDefault("confidence", ""));
                int minutes = Integer.parseInt(
                        fields.getOrDefault("minutes", ""));

                topic = new Topic(
                        exam.id(), fields.get("name"), confidence, minutes);
            } catch (NumberFormatException exception) {
                render(exchange, exam, 400,
                        "Confidence and study minutes must be whole numbers.",
                        fields);
                return;
            } catch (IllegalArgumentException exception) {
                render(exchange, exam, 400, exception.getMessage(), fields);
                return;
            }

            if ("update".equals(action)) {
                boolean updated;

                try {
                    updated = topics.update(topicId, topic);
                } catch (SQLException exception) {
                    String message = exception.getMessage();

                    if (message == null || !message.contains(
                            "Study estimate cannot be below completed minutes.")) {
                        throw exception;
                    }

                    render(exchange, exam, 400,
                            "Study time cannot be below the minutes already completed. "
                            + "Increase the estimate or cancel this edit.", fields);
                    return;
                }

                if (!updated) {

                    render(exchange, exam, 404,
                            "That topic no longer exists under this exam.",
                            Map.of());
                    return;
                }
            } else {
                topics.save(topic);
            }
        }

        exchange.getResponseHeaders().set(
                "Location", "/?saved=" + ("delete".equals(action) ? "topic-deleted" : "topic")
                        + "#topics-exam-" + exam.id());
        exchange.sendResponseHeaders(303, -1);
    }

    private static long positiveId(String value) {
        if (value != null) {
            long id = Long.parseLong(value);
            if (id > 0) {
                return id;
            }
        }

        throw new IllegalArgumentException("Invalid exam.");
    }

    private static Map<String, String> readFields(HttpExchange exchange)
            throws IOException {

        String text;

        if ("POST".equals(exchange.getRequestMethod())) {
            String type = exchange.getRequestHeaders().getFirst("Content-Type");

            if (type == null || !type.split(";")[0].trim()
                    .equalsIgnoreCase("application/x-www-form-urlencoded")) {
                throw new IllegalArgumentException("Unsupported form.");
            }

            byte[] body = exchange.getRequestBody().readNBytes(8193);

            if (body.length > 8192) {
                throw new IllegalArgumentException("Form too large.");
            }

            text = new String(body, StandardCharsets.UTF_8);
        } else {
            text = exchange.getRequestURI().getRawQuery();
        }

        Map<String, String> fields = new HashMap<>();

        if (text == null || text.isEmpty()) {
            return fields;
        }

        for (String pair : text.split("&")) {
            String[] parts = pair.split("=", 2);

            if (parts.length != 2) {
                throw new IllegalArgumentException("Invalid form.");
            }

            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = URLDecoder.decode(parts[1], StandardCharsets.UTF_8);

            if (fields.putIfAbsent(key, value) != null) {
                throw new IllegalArgumentException("Repeated field.");
            }
        }

        return fields;
    }



    private void render(
            HttpExchange exchange,
            ExamRepository.SavedExam exam,
            int status,
            String error,
            Map<String, String> fields) throws SQLException, IOException {

        send(exchange, status, "text/html",
                view.topicError(error, exam.id(), fields));
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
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
