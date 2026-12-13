package com.studyplanner;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;

public final class AvailabilityPage implements HttpHandler {


    private final AvailabilityRepository availability;
    private final AppView view;

    public AvailabilityPage(
            AvailabilityRepository availability, AppView view) {
        this.availability = availability;
        this.view = view;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        Map<String, String> fields = Map.of();

        try {
            if (!"/availability".equals(exchange.getRequestURI().getPath())) {
                send(exchange, 404, "text/plain", "Page not found.");
                return;
            }

            if ("GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Location", "/#availability");
                exchange.sendResponseHeaders(303, -1);
                return;
            }

            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET, POST");
                send(exchange, 405, "text/plain", "Method not allowed.");
                return;
            }

            fields = readFields(exchange);
            LocalDate date = LocalDate.parse(fields.getOrDefault("date", ""));
            String action = fields.getOrDefault("action", "");

            if ("saveWindow".equals(action)) {
                var slot = new AvailabilitySlot(date,
                        LocalTime.parse(fields.getOrDefault("start", "")),
                        LocalTime.parse(fields.getOrDefault("end", "")));
                String minutes = fields.getOrDefault("minutes", "").strip();
                availability.saveWindow(slot, minutes.isEmpty() ? null : Integer.valueOf(minutes));
            } else if ("deleteSlot".equals(action)) {
                long id = Long.parseLong(fields.getOrDefault("slotId", ""));
                if (id <= 0 || !availability.deleteSlot(id, date)) {
                    throw new IllegalArgumentException("That time window no longer exists. Refresh the page.");
                }
            } else if ("saveLimit".equals(action)) {
                int minutes = Integer.parseInt(
                        fields.getOrDefault("minutes", ""));

                availability.saveLimit(new DailyStudyLimit(date, minutes));
            } else if ("addSlot".equals(action)) {
                boolean dayExists = availability.findLimits().stream()
                        .anyMatch(day -> day.date().equals(date));

                if (!dayExists) {
                    throw new IllegalArgumentException(
                            "Save the day and its daily limit before adding times.");
                }

                LocalTime start = LocalTime.parse(
                        fields.getOrDefault("start", ""));
                LocalTime end = LocalTime.parse(
                        fields.getOrDefault("end", ""));

                availability.addSlot(new AvailabilitySlot(date, start, end));
            } else {
                throw new IllegalArgumentException(
                        "The requested change is not supported.");
            }

            exchange.getResponseHeaders().set(
                    "Location", "/?saved=" + ("deleteSlot".equals(action) ? "time-removed"
                            : "saveLimit".equals(action) ? "limit" : "time") + "#availability-" + date);
            exchange.sendResponseHeaders(303, -1);

        } catch (DateTimeParseException exception) {
            showError(exchange, "Please enter a valid date and time.", fields);
        } catch (NumberFormatException exception) {
            showError(exchange,
                    "The daily limit must be a whole number of minutes.", fields);
        } catch (IllegalArgumentException exception) {
            showError(exchange, exception.getMessage(), fields);
        } catch (SQLException exception) {
            String message = exception.getMessage();

            if (message != null
                    && message.contains("Availability overlaps an existing slot.")) {
                showError(exchange,
                        "That time overlaps an existing slot on this date.", fields);
            } else {
                exception.printStackTrace();
                send(exchange, 500, "text/plain",
                        "The database could not be accessed. Please try again.");
            }
        } finally {
            exchange.close();
        }
    }


    private void showError(
            HttpExchange exchange,
            String error,
            Map<String, String> fields) throws IOException {

        try {
            send(exchange, 400, "text/html",
                    view.availabilityError(error, fields));
        } catch (SQLException exception) {
            exception.printStackTrace();
            send(exchange, 500, "text/plain",
                    "The database could not be accessed. Please try again.");
        }
    }

    private static Map<String, String> readFields(HttpExchange exchange)
            throws IOException {

        String type = exchange.getRequestHeaders().getFirst("Content-Type");

        if (type == null || !type.split(";")[0].trim()
                .equalsIgnoreCase("application/x-www-form-urlencoded")) {
            throw new IllegalArgumentException("The form could not be read.");
        }

        byte[] body = exchange.getRequestBody().readNBytes(8193);

        if (body.length > 8192) {
            throw new IllegalArgumentException("The form is too large.");
        }

        Map<String, String> fields = new HashMap<>();
        String text = new String(body, StandardCharsets.UTF_8);

        for (String pair : text.split("&")) {
            String[] parts = pair.split("=", 2);

            if (parts.length != 2) {
                throw new IllegalArgumentException("The form could not be read.");
            }

            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = URLDecoder.decode(parts[1], StandardCharsets.UTF_8);

            if (fields.putIfAbsent(key, value) != null) {
                throw new IllegalArgumentException("The form has repeated fields.");
            }
        }

        return fields;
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
