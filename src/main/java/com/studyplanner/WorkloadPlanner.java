package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.util.*;

/** Earliest-deadline-first assignment targets, derived afresh from current saved commitments. */
public final class WorkloadPlanner {
  public record Busy(LocalDateTime start, LocalDateTime end, String label) {}

  public record Block(
      String assignmentId, String title, String course, String start, String end, int minutes) {}

  public record Unfit(String assignmentId, String title, int minutes, String reason) {}

  public record Plan(
      List<Block> blocks,
      List<Unfit> unfit,
      int remainingMinutes,
      int scheduledMinutes,
      String generatedAt,
      List<String> warnings) {}

  static String text(JsonNode n, String key, int max) {
    return CourseSchedule.text(n, key, max);
  }

  static int integer(JsonNode n, String key, int min, int max) {
    var v = n.path(key);
    if (!v.isIntegralNumber() || !v.canConvertToInt() || v.asInt() < min || v.asInt() > max)
      throw new IllegalArgumentException(
          "Use whole minutes / values between " + min + " and " + max + " for " + key + ".");
    return v.asInt();
  }

  static int done(JsonNode state, String id) {
    return CourseSchedule.array(state, "logs", 1000).stream()
        .filter(l -> l.path("assignmentId").asText().equals(id))
        .mapToInt(l -> l.path("minutes").asInt())
        .sum();
  }

  static int remaining(JsonNode state, JsonNode task) {
    return task.path("finished").asBoolean() || task.path("archived").asBoolean()
        ? 0
        : Math.max(0, task.path("estimate").asInt() - done(state, task.path("id").asText()));
  }

  public static void validate(JsonNode s, Clock clock) {
    var tasks = CourseSchedule.array(s, "assignments", 100);
    var ids = new HashSet<String>();
    for (var t : tasks) {
      String id = text(t, "id", 80);
      if (!id.matches("[A-Za-z0-9_-]{1,80}") || !ids.add(id))
        throw new IllegalArgumentException("Assignments need unique IDs.");
      if (text(t, "title", 150).isBlank())
        throw new IllegalArgumentException("Enter an assignment name.");
      text(t, "course", 100);
      text(t, "notes", 1000);
      integer(t, "estimate", 1, 60000);
      integer(t, "importance", 1, 3);
      try {
        var due = LocalDateTime.parse(text(t, "due", 16));
        if (due.getSecond() != 0
            || due.getNano() != 0
            || due.toLocalDate().isAfter(LocalDate.now(clock).plusDays(180)))
          throw new IllegalArgumentException();
      } catch (Exception e) {
        throw new IllegalArgumentException(
            "Choose a deadline with whole minutes, within the next 180 days. Past deadlines are"
                + " allowed for tracking overdue work.");
      }
    }
    var logIds = new HashSet<String>();
    for (var log : CourseSchedule.array(s, "logs", 1000)) {
      if (!ids.contains(text(log, "assignmentId", 80)) || !logIds.add(text(log, "id", 80)))
        throw new IllegalArgumentException("Invalid work log reference.");
      integer(log, "minutes", 1, 1440);
      text(log, "note", 300);
      try {
        if (LocalDate.parse(text(log, "date", 10)).isAfter(LocalDate.now(clock)))
          throw new IllegalArgumentException();
      } catch (Exception e) {
        throw new IllegalArgumentException("Work logs need a valid date, no later than today.");
      }
    }
    for (var t : tasks)
      if (done(s, t.path("id").asText()) > t.path("estimate").asInt())
        throw new IllegalArgumentException(
            "The estimate cannot be below time already logged for "
                + t.path("title").asText()
                + ". Increase the estimate first.");
    var routine = s.path("routine");
    window(routine);
    integer(routine, "blockMinutes", 5, 180);
    var weekdays = new HashSet<Integer>();
    for (var day : CourseSchedule.array(routine, "days", 7))
      if (!day.isIntegralNumber()
          || day.asInt() < 1
          || day.asInt() > 7
          || !weekdays.add(day.asInt()))
        throw new IllegalArgumentException("Choose unique weekdays.");
    var dates = new HashSet<String>();
    for (var day : CourseSchedule.array(s, "exceptions", 180)) {
      window(day);
      try {
        String date = text(day, "date", 10);
        LocalDate.parse(date);
        if (!dates.add(date)) throw new IllegalArgumentException();
      } catch (Exception e) {
        throw new IllegalArgumentException("Use one valid override per date.");
      }
    }
  }

  static void window(JsonNode n) {
    var start = CourseSchedule.time(text(n, "start", 5));
    var end = CourseSchedule.time(text(n, "end", 5));
    if (!start.isBefore(end))
      throw new IllegalArgumentException("Your work window must end after it starts.");
    integer(n, "minutes", 0, (int) Duration.between(start, end).toMinutes());
  }

  public static List<Busy> subtract(Busy available, List<Busy> occupied) {
    var out = new ArrayList<Busy>();
    LocalDateTime cursor = available.start;
    for (var b : occupied.stream().sorted(Comparator.comparing(Busy::start)).toList()) {
      if (!b.end.isAfter(cursor) || !b.start.isBefore(available.end)) continue;
      if (b.start.isAfter(cursor)) out.add(new Busy(cursor, b.start, "Free time"));
      if (b.end.isAfter(cursor)) cursor = b.end;
      if (!cursor.isBefore(available.end)) break;
    }
    if (cursor.isBefore(available.end)) out.add(new Busy(cursor, available.end, "Free time"));
    return out;
  }

  static final class Window {
    LocalDateTime cursor;
    final LocalDateTime end;

    Window(Busy b) {
      cursor = b.start;
      end = b.end;
    }
  }

  public static Plan generate(
      JsonNode s,
      List<Busy> occupied,
      Map<LocalDate, Integer> sharedLimits,
      Map<LocalDate, Integer> examMinutes,
      Clock clock,
      List<String> warnings) {
    validate(s, clock);
    var now = LocalDateTime.now(clock);
    var next = now.withSecond(0).withNano(0);
    if (now.getSecond() != 0 || now.getNano() != 0) next = next.plusMinutes(1);
    var tasks =
        CourseSchedule.array(s, "assignments", 100).stream()
            .filter(t -> remaining(s, t) > 0 && !t.path("paused").asBoolean())
            .sorted(
                Comparator.comparing((JsonNode t) -> t.path("due").asText())
                    .thenComparingInt(t -> -t.path("importance").asInt())
                    .thenComparing(t -> t.path("id").asText()))
            .toList();
    LocalDate last =
        tasks.stream()
            .map(t -> LocalDateTime.parse(t.path("due").asText()).toLocalDate())
            .max(LocalDate::compareTo)
            .orElse(now.toLocalDate());
    var overrides = new HashMap<LocalDate, JsonNode>();
    s.path("exceptions").forEach(n -> overrides.put(LocalDate.parse(n.path("date").asText()), n));
    var logged = new HashMap<LocalDate, Integer>();
    s.path("logs")
        .forEach(l ->
            logged.merge(
                LocalDate.parse(l.path("date").asText()), l.path("minutes").asInt(), Integer::sum));
    var budgets = new HashMap<LocalDate, Integer>();
    var windows = new ArrayList<Window>();
    var routine = s.path("routine");
    var weekdays = new HashSet<Integer>();
    routine.path("days").forEach(n -> weekdays.add(n.asInt()));
    for (var date = now.toLocalDate(); !date.isAfter(last); date = date.plusDays(1)) {
      var override = overrides.get(date);
      var day = override == null ? routine : override;
      if (override == null && !weekdays.contains(date.getDayOfWeek().getValue())) continue;
      int budget = day.path("minutes").asInt() - logged.getOrDefault(date, 0);
      budgets.put(date, Math.max(0, budget));
      var from = date.atTime(LocalTime.parse(day.path("start").asText()));
      var end = date.atTime(LocalTime.parse(day.path("end").asText()));
      if (from.isBefore(next)) from = next;
      if (!from.isBefore(end)) continue;
      for (var free : subtract(new Busy(from, end, "Assignment window"), occupied))
        windows.add(new Window(free));
    }
    var blocks = new ArrayList<Block>();
    var unfit = new ArrayList<Unfit>();
    int total = 0, scheduled = 0, blockSize = routine.path("blockMinutes").asInt();
    for (var task : tasks) {
      int left = remaining(s, task);
      total += left;
      var due = LocalDateTime.parse(task.path("due").asText());
      for (var w : windows) {
        if (left == 0) break;
        if (!w.cursor.isBefore(due)) continue;
        var end = w.end.isBefore(due) ? w.end : due;
        var date = w.cursor.toLocalDate();
        int cap = budgets.getOrDefault(date, 0);
        while (left > 0 && cap > 0 && w.cursor.isBefore(end)) {
          int amount =
              Math.min(
                  Math.min(left, cap),
                  Math.min(blockSize, (int) Duration.between(w.cursor, end).toMinutes()));
          if (amount <= 0) break;
          var stop = w.cursor.plusMinutes(amount);
          blocks.add(
              new Block(
                  task.path("id").asText(),
                  task.path("title").asText(),
                  task.path("course").asText(),
                  w.cursor.toString(),
                  stop.toString(),
                  amount));
          left -= amount;
          cap -= amount;
          scheduled += amount;
          w.cursor = stop;
        }
        budgets.put(date, cap);
      }
      if (left > 0)
        unfit.add(
            new Unfit(
                task.path("id").asText(),
                task.path("title").asText(),
                left,
                !due.isAfter(now)
                    ? "Deadline passed. Choose a revised deadline if an extension was granted."
                    : "Not enough usable time before the deadline. Add a work window, revise the"
                        + " estimate, or agree on an extension."));
    }
    return new Plan(
        List.copyOf(blocks),
        List.copyOf(unfit),
        total,
        scheduled,
        now.toString(),
        List.copyOf(warnings));
  }
}
