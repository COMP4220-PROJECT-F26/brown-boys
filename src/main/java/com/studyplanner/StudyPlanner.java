package com.studyplanner;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class StudyPlanner {

    public record Task(
            long examId,
            long topicId,
            String examName,
            String topicName,
            LocalDate examDate,
            int confidence,
            int remainingMinutes) {

        public Task {
            if (examId <= 0 || topicId <= 0 || examDate == null
                    || examName == null || examName.isBlank()
                    || topicName == null || topicName.isBlank()
                    || confidence < 1 || confidence > 5
                    || remainingMinutes < 0) {
                throw new IllegalArgumentException("Invalid study task.");
            }
        }
    }

    public record Session(Task task, LocalDateTime start, int minutes) {
        public Session {
            if (task == null || start == null || minutes <= 0
                    || start.getSecond() != 0 || start.getNano() != 0) {
                throw new IllegalArgumentException("Invalid study session.");
            }
        }

        public LocalDateTime end() {
            return start.plusMinutes(minutes);
        }
    }

    public record Shortfall(Task task, int minutes) {}

    public record Plan(List<Session> sessions, List<Shortfall> shortfalls) {
        public Plan {
            sessions = List.copyOf(sessions);
            shortfalls = List.copyOf(shortfalls);
        }
    }

    private static final class Window {
        private LocalDateTime cursor;
        private final LocalDateTime end;

        private Window(LocalDateTime cursor, LocalDateTime end) {
            this.cursor = cursor;
            this.end = end;
        }
    }

    public Plan generate(
            List<Task> tasks,
            List<AvailabilitySlot> availability,
            List<DailyStudyLimit> limits,
            Clock clock) {

        return generate(tasks, availability, limits, List.of(), clock);
    }

    public Plan generate(
            List<Task> tasks,
            List<AvailabilitySlot> availability,
            List<DailyStudyLimit> limits,
            List<Session> reservedSessions,
            Clock clock) {

        Map<LocalDate, Integer> dailyLimits = new HashMap<>();

        for (DailyStudyLimit limit : limits) {
            if (dailyLimits.put(limit.date(), limit.minutes()) != null) {
                throw new IllegalArgumentException(
                        "A date has more than one daily limit.");
            }
        }

        var orderedSlots = availability.stream()
                .sorted(Comparator.comparing(AvailabilitySlot::date)
                        .thenComparing(AvailabilitySlot::start))
                .toList();

        for (int i = 1; i < orderedSlots.size(); i++) {
            if (orderedSlots.get(i - 1).overlaps(orderedSlots.get(i))) {
                throw new IllegalArgumentException(
                        "Available time slots overlap.");
            }
        }

        var reserved = reservedSessions.stream()
                .sorted(Comparator.comparing(Session::start))
                .toList();

        for (int i = 0; i < reserved.size(); i++) {
            Session session = reserved.get(i);

            if (!session.start().toLocalDate()
                    .equals(session.end().toLocalDate())) {
                throw new IllegalArgumentException(
                        "A protected session crosses midnight.");
            }

            if (i > 0 && reserved.get(i - 1).end()
                    .isAfter(session.start())) {
                throw new IllegalArgumentException(
                        "Protected sessions overlap.");
            }
        }

        LocalDateTime now = LocalDateTime.now(clock);

        if (now.getSecond() != 0 || now.getNano() != 0) {
            now = now.withSecond(0).withNano(0).plusMinutes(1);
        }

        List<Window> windows = new ArrayList<>();

        for (AvailabilitySlot slot : orderedSlots) {
            LocalDateTime cursor = slot.date().atTime(slot.start());
            LocalDateTime end = slot.date().atTime(slot.end());

            if (cursor.isBefore(now)) {
                cursor = now;
            }

            if (!cursor.isBefore(end)) {
                continue;
            }

            for (Session protectedSession : reserved) {
                if (!protectedSession.end().isAfter(cursor)
                        || !protectedSession.start().isBefore(end)) {
                    continue;
                }

                if (protectedSession.start().isAfter(cursor)) {
                    windows.add(new Window(
                            cursor, protectedSession.start()));
                }

                cursor = protectedSession.end();

                if (!cursor.isBefore(end)) {
                    break;
                }
            }

            if (cursor.isBefore(end)) {
                windows.add(new Window(cursor, end));
            }
        }

        var orderedTasks = tasks.stream()
                .sorted(Comparator.comparing(Task::examDate)
                        .thenComparingLong(Task::examId)
                        .thenComparingInt(Task::confidence)
                        .thenComparingLong(Task::topicId))
                .toList();

        List<Session> sessions = new ArrayList<>();
        List<Shortfall> shortfalls = new ArrayList<>();
        Map<LocalDate, Integer> usedMinutes = new HashMap<>();
        Set<Long> topicIds = new HashSet<>();

        for (Session session : reserved) {
            usedMinutes.merge(
                    session.start().toLocalDate(),
                    session.minutes(),
                    Integer::sum);
        }

        for (Task task : orderedTasks) {
            if (!topicIds.add(task.topicId())) {
                throw new IllegalArgumentException(
                        "A topic appears more than once in the planning input.");
            }

            int remaining = task.remainingMinutes();

            for (Window window : windows) {
                if (remaining == 0) {
                    break;
                }

                LocalDate date = window.cursor.toLocalDate();

                if (!date.isBefore(task.examDate())) {
                    continue;
                }

                int freeMinutes = (int) Duration.between(
                        window.cursor, window.end).toMinutes();

                int dailyRemaining = dailyLimits.getOrDefault(date, 0)
                        - usedMinutes.getOrDefault(date, 0);

                int allocated = Math.min(
                        remaining, Math.min(freeMinutes, dailyRemaining));

                if (allocated <= 0) {
                    continue;
                }

                sessions.add(new Session(task, window.cursor, allocated));

                window.cursor = window.cursor.plusMinutes(allocated);
                usedMinutes.put(date,
                        usedMinutes.getOrDefault(date, 0) + allocated);

                remaining -= allocated;
            }

            if (remaining > 0) {
                shortfalls.add(new Shortfall(task, remaining));
            }
        }

        sessions.sort(Comparator.comparing(Session::start));

        return new Plan(sessions, shortfalls);
    }
}
