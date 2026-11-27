package com.studyplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import java.util.*;

/** Local, bounded comparison of user-confirmed complete section packages. */
public final class CourseSchedule {
  public record Meeting(int day, LocalTime start, LocalTime end, String location) {}

  public record Option(String id, String name, boolean asynchronous, List<Meeting> meetings) {}

  public record Course(String code, String name, boolean checked, List<Option> options) {}

  public record Result(
      List<List<String>> choices, boolean limited, int explored, List<String> conflicts) {}

  static String text(JsonNode n, String key, int max) {
    if (!n.path(key).isTextual() || n.path(key).asText().length() > max)
      throw new IllegalArgumentException("Check the " + key + " field.");
    return n.path(key).asText().strip();
  }

  static List<JsonNode> array(JsonNode n, String key, int max) {
    var a = n.path(key);
    if (!a.isArray() || a.size() > max)
      throw new IllegalArgumentException("Too many or invalid " + key + ".");
    var list = new ArrayList<JsonNode>();
    a.forEach(list::add);
    return list;
  }

  static String code(String code) {
    if (!code.matches("[A-Z]{3,4}-[0-9]{4}"))
      throw new IllegalArgumentException("Use a course code such as COMP-1400.");
    return code;
  }

  static LocalTime time(String value) {
    if (!value.matches("[0-2][0-9]:[0-5][0-9]"))
      throw new IllegalArgumentException("Use whole-minute times.");
    try {
      return LocalTime.parse(value);
    } catch (Exception e) {
      throw new IllegalArgumentException("Choose valid times.");
    }
  }

  static Set<String> coreCodes() {
    try (var input = CourseSchedule.class.getResourceAsStream("/static/schedule-catalog.json")) {
      var data = AssignmentReview.JSON.readTree(input);
      var codes = new HashSet<String>();
      data.path("required").forEach(c -> codes.add(c.asText()));
      data.path("alternatives").forEach(group -> group.forEach(c -> codes.add(c.asText())));
      return codes;
    } catch (Exception error) {
      throw new IllegalStateException("The program requirement catalog could not be read.");
    }
  }

  public static List<Course> validate(JsonNode state) {
    if (!state.isObject()) throw new IllegalArgumentException("Invalid schedule data.");
    if (!text(state, "calendar", 40).equals("Winter 2027"))
      throw new IllegalArgumentException("This checklist supports the Winter 2027 calendar only.");
    text(state, "term", 100);
    text(state, "notes", 2000);
    LocalDate start, end;
    try {
      start = LocalDate.parse(text(state, "startDate", 10));
      end = LocalDate.parse(text(state, "endDate", 10));
    } catch (Exception e) {
      throw new IllegalArgumentException("Choose valid term dates.");
    }
    if (end.isBefore(start) || start.plusMonths(12).isBefore(end))
      throw new IllegalArgumentException("Term end must follow its start, within 12 months.");
    var completed = new HashSet<String>();
    for (var c : array(state, "completed", 100))
      if (!c.isTextual() || !completed.add(code(c.asText())))
        throw new IllegalArgumentException("Repeated or invalid completed course.");
    var progress = new HashSet<String>();
    for (var c : array(state, "inProgress", 100))
      if (!c.isTextual() || completed.contains(code(c.asText())) || !progress.add(c.asText()))
        throw new IllegalArgumentException("A course cannot be both completed and in progress.");
    if (state.has("extraCourses")) {
      var extraCodes = new HashSet<String>();
      for (var extra : array(state, "extraCourses", 100)) {
        String extraCode = code(text(extra, "code", 9));
        text(extra, "name", 150);
        if (!extraCodes.add(extraCode))
          throw new IllegalArgumentException("Repeated extra course.");
      }
    }
    if (state.has("electiveAssignments")) {
      var assigned = new HashSet<String>();
      for (var assignment : array(state, "electiveAssignments", 100)) {
        String course = code(text(assignment, "code", 9));
        if (coreCodes().contains(course))
          throw new IllegalArgumentException(
              "Core courses and listed math alternatives cannot also fill an elective category.");
        if (!assignment.path("reviewed").asBoolean())
          throw new IllegalArgumentException(
              "Review elective category eligibility before assigning a course.");
        String bucket = text(assignment, "bucket", 20);
        if (!assigned.add(course) || !Set.of("comp", "arts", "social", "free").contains(bucket))
          throw new IllegalArgumentException(
              "Assign each elective course to only one valid category.");
        if (bucket.equals("comp") && (!course.startsWith("COMP-") || course.endsWith("7")))
          throw new IllegalArgumentException(
              "Additional COMP electives must be COMP courses excluding COMP-XXX7.");
      }
    }
    if (state.has("electiveInterests")) text(state, "electiveInterests", 300);
    var ids = new HashSet<String>();
    var codes = new HashSet<String>();
    var result = new ArrayList<Course>();
    for (var c : array(state, "courses", 12)) {
      String code = code(text(c, "code", 9));
      if (!codes.add(code))
        throw new IllegalArgumentException("Each course can appear only once in the term.");
      String name = text(c, "name", 150);
      if (name.isEmpty()) throw new IllegalArgumentException("Enter a course name.");
      var options = new ArrayList<Option>();
      for (var o : array(c, "options", 12)) {
        String id = text(o, "id", 80), label = text(o, "name", 150);
        if (!id.matches("[a-zA-Z0-9_-]{1,80}") || !ids.add(id) || label.isEmpty())
          throw new IllegalArgumentException("Section options need unique IDs and names.");
        boolean async = o.path("asynchronous").asBoolean();
        var meetings = new ArrayList<Meeting>();
        for (var m : array(o, "meetings", 12)) {
          int day = m.path("day").asInt(0);
          if (day < 1 || day > 7)
            throw new IllegalArgumentException("Choose a day from Monday through Sunday.");
          LocalTime from = time(text(m, "start", 5)), to = time(text(m, "end", 5));
          if (!from.isBefore(to))
            throw new IllegalArgumentException(
                "Each meeting must finish after it starts on the same day.");
          Meeting meeting = new Meeting(day, from, to, text(m, "location", 150));
          if (meetings.stream().anyMatch(old -> overlap(old, meeting)))
            throw new IllegalArgumentException("Meetings inside one section option overlap.");
          meetings.add(meeting);
        }
        if (async != meetings.isEmpty())
          throw new IllegalArgumentException(
              "Add meetings for a timed option; asynchronous options must have no meetings.");
        options.add(new Option(id, label, async, List.copyOf(meetings)));
      }
      result.add(new Course(code, name, c.path("checked").asBoolean(), List.copyOf(options)));
    }
    array(state, "selected", 12);
    return List.copyOf(result);
  }

  static boolean overlap(Meeting a, Meeting b) {
    return a.day == b.day && a.start.isBefore(b.end) && b.start.isBefore(a.end);
  }

  static boolean occurs(Meeting m, LocalDate start, LocalDate end) {
    return !start.plusDays((m.day - start.getDayOfWeek().getValue() + 7) % 7).isAfter(end);
  }

  public static Result solve(JsonNode state) {
    var courses = validate(state);
    if (!state.path("calendarConfirmed").asBoolean())
      throw new IllegalArgumentException(
          "Confirm that this calendar version is the one you intend to plan with.");
    if (courses.isEmpty())
      throw new IllegalArgumentException("Choose at least one course for this term.");
    var completed = new HashSet<String>();
    state.path("completed").forEach(c -> completed.add(c.asText()));
    for (var c : courses) {
      if (completed.contains(c.code))
        throw new IllegalArgumentException(
            c.code
                + " is already marked completed. Remove it from this term or correct your"
                + " checklist.");
      if (!c.checked)
        throw new IllegalArgumentException(
            "Review prerequisites, restrictions and allowed section pairings for " + c.code + ".");
      if (c.options.isEmpty())
        throw new IllegalArgumentException(
            "Add at least one complete section option for " + c.code + ".");
    }
    var search =
        new Search(
            courses,
            LocalDate.parse(state.path("startDate").asText()),
            LocalDate.parse(state.path("endDate").asText()));
    search.visit(0, new ArrayList<>(), new ArrayList<>());
    return new Result(
        List.copyOf(search.results), search.limited, search.nodes, List.copyOf(search.conflicts));
  }

  static final class Search {
    final List<Course> courses;
    final LocalDate start, end;
    final List<List<String>> results = new ArrayList<>();
    final LinkedHashSet<String> conflicts = new LinkedHashSet<>();
    int nodes;
    boolean limited;

    Search(List<Course> courses, LocalDate start, LocalDate end) {
      this.courses = courses;
      this.start = start;
      this.end = end;
    }

    record Placed(Meeting meeting, String course, String option) {}

    void visit(int index, List<String> chosen, List<Placed> meetings) {
      if (++nodes > 100000) {
        limited = true;
        return;
      }
      if (index == courses.size()) {
        if (results.size() == 50) {
          limited = true;
          return;
        }
        results.add(List.copyOf(chosen));
        return;
      }
      var course = courses.get(index);
      for (var o : course.options) {
        if (limited) return;
        var active = o.meetings.stream().filter(m -> occurs(m, start, end)).toList();
        boolean clash = false;
        for (var m : active)
          for (var old : meetings)
            if (overlap(m, old.meeting)) {
              clash = true;
              if (conflicts.size() < 12)
                conflicts.add(
                    course.code
                        + " / "
                        + o.name
                        + " ("
                        + DayOfWeek.of(m.day)
                        + " "
                        + m.start
                        + "–"
                        + m.end
                        + ") overlaps "
                        + old.course
                        + " / "
                        + old.option
                        + " ("
                        + old.meeting.start
                        + "–"
                        + old.meeting.end
                        + "). Overlap: "
                        + (m.start.isAfter(old.meeting.start) ? m.start : old.meeting.start)
                        + "–"
                        + (m.end.isBefore(old.meeting.end) ? m.end : old.meeting.end)
                        + ".");
            }
        if (clash) continue;
        chosen.add(o.id);
        var next = new ArrayList<>(meetings);
        for (var meeting : active) next.add(new Placed(meeting, course.code, o.name));
        visit(index + 1, chosen, next);
        chosen.removeLast();
      }
    }
  }

  public static void checkSelection(JsonNode state) {
    var courses = validate(state);
    var selected = state.path("selected");
    if (selected.isEmpty()) return;
    if (selected.size() != courses.size())
      throw new IllegalArgumentException("Select one complete option for every course.");
    var chosen = new HashSet<String>();
    for (var id : selected)
      if (!id.isTextual() || !chosen.add(id.asText()))
        throw new IllegalArgumentException("Invalid saved option selection.");
    var narrowed = state.deepCopy();
    var array = ((ObjectNode) narrowed).putArray("courses");
    for (var raw : state.path("courses")) {
      var copy = (ObjectNode) raw.deepCopy();
      var options = copy.putArray("options");
      for (var o : raw.path("options")) if (chosen.contains(o.path("id").asText())) options.add(o);
      if (options.size() != 1)
        throw new IllegalArgumentException("A selected section no longer exists.");
      array.add(copy);
    }
    if (solve(narrowed).choices.isEmpty())
      throw new IllegalArgumentException("The selected timetable has a clash.");
  }
}
