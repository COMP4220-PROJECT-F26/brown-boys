package com.studyplanner;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.sql.*;

/** A separate table; saving schedules never changes exams, mistakes or uploaded PDFs. */
public final class CourseScheduleStore {
  private final String url;

  public CourseScheduleStore(Path database) throws SQLException {
    url = "jdbc:sqlite:" + database.toAbsolutePath();
    try (var c = Database.open(url);
        var s = c.createStatement()) {
      s.execute(
          "CREATE TABLE IF NOT EXISTS course_schedule_state (id INTEGER PRIMARY KEY CHECK(id=1),"
              + " revision INTEGER NOT NULL, json TEXT NOT NULL)");
    }
  }

  public ObjectNode load() throws Exception {
    try (var c = Database.open(url);
        var s = c.createStatement();
        var r = s.executeQuery("SELECT revision,json FROM course_schedule_state WHERE id=1")) {
      if (r.next()) {
        var node = (ObjectNode) AssignmentReview.JSON.readTree(r.getString(2));
        node.put("revision", r.getLong(1));
        return node;
      }
    }
    return (ObjectNode)
        AssignmentReview.JSON.readTree(
            "{\"revision\":0,\"calendar\":\"Winter"
                + " 2027\",\"calendarConfirmed\":false,\"term\":\"Winter"
                + " 2027\",\"startDate\":\"2027-01-01\",\"endDate\":\"2027-04-30\",\"notes\":\"\",\"completed\":[],\"inProgress\":[],\"courses\":[],\"selected\":[]}");
  }

  public void save(ObjectNode state) throws Exception {
    CourseSchedule.validate(state);
    CourseSchedule.checkSelection(state);
    long revision = state.path("revision").asLong(-1);
    if (revision < 0) throw new IllegalArgumentException("Reload the saved schedule first.");
    String json = AssignmentReview.JSON.writeValueAsString(state);
    try (var c = Database.open(url)) {
      c.setAutoCommit(false);
      try {
        if (revision == 0) {
          try (var s =
              c.prepareStatement(
                  "INSERT OR IGNORE INTO course_schedule_state(id,revision,json) VALUES(1,1,?)")) {
            s.setString(1, json);
            if (s.executeUpdate() != 1)
              throw new IllegalArgumentException(
                  "Another tab saved a newer version. Reload before saving; your entries have not"
                      + " been replaced.");
          }
        } else
          try (var s =
              c.prepareStatement(
                  "UPDATE course_schedule_state SET revision=revision+1,json=? WHERE id=1 AND"
                      + " revision=?")) {
            s.setString(1, json);
            s.setLong(2, revision);
            if (s.executeUpdate() != 1)
              throw new IllegalArgumentException(
                  "Another tab saved a newer version. Reload before saving; your entries have not"
                      + " been replaced.");
          }
        SharedCalendar.dirty(c);
        c.commit();
      } catch (Exception error) {
        c.rollback();
        throw error;
      }
    }
    state.put("revision", revision + 1);
  }
}
