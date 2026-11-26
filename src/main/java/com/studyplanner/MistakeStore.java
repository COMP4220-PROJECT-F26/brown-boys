package com.studyplanner;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Assignment drafts, review snapshots and practice attempts are separate from planning data. */
public final class MistakeStore {
  public record Assignment(
      long id,
      String title,
      String instructions,
      String rubric,
      String answers,
      BigDecimal maxMarks,
      String status,
      String feedback,
      String error,
      Instant created,
      String visualRequirements,
      String visualAnswers,
      boolean visualUncertain) {
    public Assignment(
        long id,
        String title,
        String instructions,
        String rubric,
        String answers,
        BigDecimal maxMarks,
        String status,
        String feedback,
        String error,
        Instant created) {
      this(
          id,
          title,
          instructions,
          rubric,
          answers,
          maxMarks,
          status,
          feedback,
          error,
          created,
          "",
          "",
          false);
    }
  }

  public record SavedMistake(
      long id,
      long assignmentId,
      String assignmentTitle,
      String question,
      String topic,
      String reason,
      String originalAnswer,
      String explanation,
      String improvement,
      String latestResult,
      int attempts,
      String pdfSources) {}

  private final String url;
  private final VisionDocuments documents;

  public VisionDocuments documents() {
    return documents;
  }

  public MistakeStore(Path file) throws SQLException {
    url = "jdbc:sqlite:" + file.toAbsolutePath();
    try (var c = open();
        var s = c.createStatement()) {
      s.executeUpdate(
          """
          CREATE TABLE IF NOT EXISTS mistake_assignments (
              id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL,
              instructions TEXT NOT NULL, rubric TEXT NOT NULL DEFAULT '',
              answers TEXT NOT NULL DEFAULT '', max_marks TEXT,
              status TEXT NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','GRADING','REVIEW','FAILED')),
              feedback TEXT NOT NULL DEFAULT '', error TEXT NOT NULL DEFAULT '', created_at TEXT NOT NULL)
          """);
      s.executeUpdate(
          """
          CREATE TABLE IF NOT EXISTS tracked_mistakes (
              id INTEGER PRIMARY KEY AUTOINCREMENT, assignment_id INTEGER NOT NULL,
              item_index INTEGER NOT NULL, review_key TEXT NOT NULL, assignment_title TEXT NOT NULL, question TEXT NOT NULL,
              topic TEXT NOT NULL, reason TEXT NOT NULL, original_answer TEXT NOT NULL,
              explanation TEXT NOT NULL, improvement TEXT NOT NULL, created_at TEXT NOT NULL,
              UNIQUE(assignment_id, review_key, item_index),
              FOREIGN KEY(assignment_id) REFERENCES mistake_assignments(id))
          """);
      s.executeUpdate(
          """
          CREATE TABLE IF NOT EXISTS mistake_retries (
              id INTEGER PRIMARY KEY AUTOINCREMENT, mistake_id INTEGER NOT NULL,
              answer TEXT NOT NULL, result TEXT NOT NULL CHECK(result IN ('NEEDS_PRACTICE','CORRECT')),
              attempted_at TEXT NOT NULL, FOREIGN KEY(mistake_id) REFERENCES tracked_mistakes(id))
          """);
      s.executeUpdate(
          "CREATE INDEX IF NOT EXISTS mistake_retry_lookup ON mistake_retries(mistake_id,id)");
      s.executeUpdate(
          "CREATE TABLE IF NOT EXISTS independent_reviews(cache_key TEXT PRIMARY KEY,reference TEXT"
              + " NOT NULL)");
      boolean sources = false;
      try (var columns = s.executeQuery("PRAGMA table_info(tracked_mistakes)")) {
        while (columns.next()) if ("pdf_sources".equals(columns.getString("name"))) sources = true;
      }
      if (!sources)
        s.executeUpdate(
            "ALTER TABLE tracked_mistakes ADD COLUMN pdf_sources TEXT NOT NULL DEFAULT '{}'");
    }
    documents = new VisionDocuments(file);
  }

  public String reviewSetting(long id, String field) throws SQLException {
    try (var c = open();
        var statement = c.createStatement()) {
      statement.executeUpdate(
          "CREATE TABLE IF NOT EXISTS review_requirements(assignment_id INTEGER PRIMARY KEY, ids"
              + " TEXT NOT NULL, marks TEXT NOT NULL)");
      try (var q =
          c.prepareStatement("SELECT ids,marks FROM review_requirements WHERE assignment_id=?")) {
        q.setLong(1, id);
        try (var r = q.executeQuery()) {
          return r.next() ? r.getString(field.equals("ids") ? 1 : 2) : "";
        }
      }
    }
  }

  public synchronized void reviewSettings(long id, String ids, String marks) throws SQLException {
    var parsed = ReviewRequirements.ids(ids);
    ReviewRequirements.marks(marks, parsed);
    var assignment =
        find(id)
            .orElseThrow(() -> new IllegalArgumentException("That assignment no longer exists."));
    if (assignment.status().equals("GRADING"))
      throw new IllegalArgumentException(
          "Wait for the current review or cancel it before changing review settings.");
    String oldIds = reviewSetting(id, "ids"), oldMarks = reviewSetting(id, "marks");
    String normalized = String.join(", ", parsed);
    if (!oldIds.equals(normalized) || !oldMarks.equals(marks)) {
      try (var c = open();
          var q =
              c.prepareStatement(
                  "UPDATE mistake_assignments SET status='DRAFT',feedback='',error='' WHERE id=?"
                      + " AND status<>'GRADING'")) {
        q.setLong(1, id);
        q.executeUpdate();
      }
    }
    try (var c = open();
        var q =
            c.prepareStatement(
                "INSERT INTO review_requirements(assignment_id,ids,marks) VALUES(?,?,?) ON"
                    + " CONFLICT(assignment_id) DO UPDATE SET"
                    + " ids=excluded.ids,marks=excluded.marks")) {
      q.setLong(1, id);
      q.setString(2, String.join(", ", parsed));
      q.setString(3, marks);
      q.executeUpdate();
    }
  }

  private Connection open() throws SQLException {
    return Database.open(url);
  }

  public String reference(String key) throws SQLException {
    try (var c = open();
        var s = c.prepareStatement("SELECT reference FROM independent_reviews WHERE cache_key=?")) {
      s.setString(1, key);
      try (var r = s.executeQuery()) {
        return r.next() ? r.getString(1) : "";
      }
    }
  }

  public void reference(String key, String reference) throws SQLException {
    try (var c = open();
        var s =
            c.prepareStatement(
                "INSERT INTO independent_reviews(cache_key,reference) VALUES(?,?) ON"
                    + " CONFLICT(cache_key) DO UPDATE SET reference=excluded.reference")) {
      s.setString(1, key);
      s.setString(2, reference);
      s.executeUpdate();
    }
  }

  public static void validate(
      String title, String instructions, String rubric, String answers, BigDecimal marks) {
    if (title == null || title.isBlank() || title.length() > 120)
      throw new IllegalArgumentException("Enter an assignment name of up to 120 characters.");
    if (instructions == null || instructions.isBlank())
      throw new IllegalArgumentException("Add the assignment instructions first.");
    if (rubric == null || answers == null)
      throw new IllegalArgumentException("The assignment could not be read.");
    if (instructions.length() + rubric.length() + answers.length() > 12000)
      throw new IllegalArgumentException(
          "Free-tier mode supports up to 12,000 characters across instructions, rubric and answers."
              + " Check a smaller section; nothing was cut off.");
    if (marks != null
        && (marks.signum() <= 0
            || marks.compareTo(new BigDecimal("10000")) > 0
            || marks.scale() > 2))
      throw new IllegalArgumentException(
          "Total marks must be a positive number up to 10,000, with at most two decimal places.");
  }

  public long save(
      long id,
      String title,
      String instructions,
      String rubric,
      String answers,
      BigDecimal marks,
      Instant now)
      throws SQLException {
    return save(id, title, instructions, rubric, answers, marks, now, Map.of());
  }

  public long save(
      long id,
      String title,
      String instructions,
      String rubric,
      String answers,
      BigDecimal marks,
      Instant now,
      Map<String, String> documentChanges)
      throws SQLException {
    validate(title, instructions, rubric, answers, marks);
    try (var c = open()) {
      c.setAutoCommit(false);
      try {
        if (id == 0) {
          try (var statement =
              c.prepareStatement(
                  "INSERT INTO"
                      + " mistake_assignments(title,instructions,rubric,answers,max_marks,created_at)"
                      + " VALUES(?,?,?,?,?,?)")) {
            bind(statement, title, instructions, rubric, answers, marks);
            statement.setString(6, now.toString());
            statement.executeUpdate();
          }
          try (var statement = c.createStatement();
              var r = statement.executeQuery("SELECT last_insert_rowid()")) {
            r.next();
            id = r.getLong(1);
          }
        } else {
          try (var statement =
              c.prepareStatement(
                  "UPDATE mistake_assignments SET"
                      + " title=?,instructions=?,rubric=?,answers=?,max_marks=?,status='DRAFT',feedback='',error=''"
                      + " WHERE id=? AND status<>'GRADING'")) {
            bind(statement, title, instructions, rubric, answers, marks);
            statement.setLong(6, id);
            if (statement.executeUpdate() != 1)
              throw new IllegalArgumentException(
                  "That assignment is missing or is still being checked. Refresh the page.");
          }
        }
        documents.bind(c, id, documentChanges);
        c.commit();
        return id;
      } catch (SQLException | RuntimeException e) {
        c.rollback();
        throw e;
      }
    }
  }

  private static void bind(
      PreparedStatement s,
      String title,
      String instructions,
      String rubric,
      String answers,
      BigDecimal marks)
      throws SQLException {
    s.setString(1, title.strip());
    s.setString(2, instructions.strip());
    s.setString(3, rubric.strip());
    s.setString(4, answers.strip());
    if (marks == null) s.setNull(5, Types.VARCHAR);
    else s.setString(5, marks.toPlainString());
  }

  public Optional<Assignment> find(long id) throws SQLException {
    var found = assignments().stream().filter(a -> a.id() == id).findFirst();
    if (found.isEmpty()) return found;
    var a = found.get();
    var visual = documents.context(id);
    return Optional.of(
        new Assignment(
            a.id(),
            a.title(),
            a.instructions(),
            a.rubric(),
            a.answers(),
            a.maxMarks(),
            a.status(),
            a.feedback(),
            a.error(),
            a.created(),
            visual.requirements(),
            visual.answers(),
            visual.uncertain()));
  }

  public List<Assignment> assignments() throws SQLException {
    var list = new ArrayList<Assignment>();
    try (var c = open();
        var s = c.createStatement();
        var r = s.executeQuery("SELECT * FROM mistake_assignments ORDER BY id DESC")) {
      while (r.next())
        list.add(
            new Assignment(
                r.getLong("id"),
                r.getString("title"),
                r.getString("instructions"),
                r.getString("rubric"),
                r.getString("answers"),
                r.getString("max_marks") == null ? null : new BigDecimal(r.getString("max_marks")),
                r.getString("status"),
                r.getString("feedback"),
                r.getString("error"),
                Instant.parse(r.getString("created_at"))));
    }
    return List.copyOf(list);
  }

  public boolean claim(long id) throws SQLException {
    try (var c = open();
        var s =
            c.prepareStatement(
                "UPDATE mistake_assignments SET status='GRADING',error='' WHERE id=? AND"
                    + " status<>'GRADING'")) {
      s.setLong(1, id);
      return s.executeUpdate() == 1;
    }
  }

  public void finish(long id, String feedback, String error) throws SQLException {
    try (var c = open();
        var s =
            c.prepareStatement(
                "UPDATE mistake_assignments SET status=?,feedback=?,error=? WHERE id=? AND"
                    + " status='GRADING'")) {
      s.setString(1, error.isEmpty() ? "REVIEW" : "FAILED");
      s.setString(2, feedback);
      s.setString(3, error);
      s.setLong(4, id);
      s.executeUpdate();
    }
  }

  public void recoverInterrupted() throws SQLException {
    try (var c = open();
        var s = c.createStatement()) {
      s.executeUpdate(
          "UPDATE mistake_assignments SET status='FAILED',error='The server stopped during this"
              + " check. Your answers are saved; you can try again.' WHERE status='GRADING'");
    }
  }

  public void saveMistakes(
      Assignment a, AssignmentReview review, List<Integer> indices, Instant now)
      throws SQLException {
    saveMistakes(a, review, indices, Map.of(), now);
  }

  public void saveMistakes(
      Assignment a,
      AssignmentReview review,
      List<Integer> indices,
      Map<Integer, AssignmentReview.Item> corrections,
      Instant now)
      throws SQLException {
    if (!"REVIEW".equals(a.status()))
      throw new IllegalArgumentException("Finish checking this assignment first.");
    var chosen = new LinkedHashSet<>(indices);
    for (int i : chosen)
      if (i < 0 || i >= review.items().size())
        throw new IllegalArgumentException(
            "One of the selected feedback items is no longer available.");
    try (var c = open()) {
      c.setAutoCommit(false);
      try (var s =
          c.prepareStatement(
              """
              INSERT INTO tracked_mistakes(assignment_id,item_index,review_key,assignment_title,question,topic,reason,original_answer,explanation,improvement,created_at,pdf_sources)
              VALUES(?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(assignment_id,review_key,item_index) DO UPDATE SET question=excluded.question,topic=excluded.topic,reason=excluded.reason,explanation=excluded.explanation,improvement=excluded.improvement
              """)) {
        for (int i : chosen) {
          var item = corrections.getOrDefault(i, review.items().get(i));
          s.setLong(1, a.id());
          s.setInt(2, i);
          s.setString(3, reviewKey(a.feedback()));
          s.setString(4, a.title());
          s.setString(5, item.question());
          s.setString(6, item.topic());
          s.setString(7, item.reason());
          s.setString(8, item.answerExcerpt());
          s.setString(9, item.explanation());
          s.setString(10, item.improvement());
          s.setString(11, now.toString());
          try {
            s.setString(12, AssignmentReview.JSON.writeValueAsString(documents.bindings(a.id())));
          } catch (java.io.IOException e) {
            throw new SQLException("Could not save PDF references.", e);
          }
          s.executeUpdate();
        }
        c.commit();
      } catch (SQLException | RuntimeException e) {
        try {
          c.rollback();
        } catch (SQLException rollback) {
          e.addSuppressed(rollback);
        }
        throw e;
      }
    }
  }

  static String reviewKey(String feedback) {
    try {
      return java.util.HexFormat.of()
          .formatHex(
              java.security.MessageDigest.getInstance("SHA-256")
                  .digest(feedback.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public void retry(long id, String answer, String result, Instant now) throws SQLException {
    if (answer == null || answer.isBlank() || answer.length() > 12000)
      throw new IllegalArgumentException(
          "Write your retry answer first (up to 12,000 characters).");
    if (!Set.of("CORRECT", "NEEDS_PRACTICE").contains(result))
      throw new IllegalArgumentException("Choose how your retry went.");
    try (var c = open();
        var s =
            c.prepareStatement(
                "INSERT INTO mistake_retries(mistake_id,answer,result,attempted_at) SELECT id,?,?,?"
                    + " FROM tracked_mistakes WHERE id=?")) {
      s.setString(1, answer.strip());
      s.setString(2, result);
      s.setString(3, now.toString());
      s.setLong(4, id);
      if (s.executeUpdate() != 1)
        throw new IllegalArgumentException("That saved mistake no longer exists.");
    }
  }

  public record Retry(String answer, String result, Instant attempted) {}

  public List<Retry> retries(long mistakeId) throws SQLException {
    var list = new ArrayList<Retry>();
    try (var c = open();
        var s =
            c.prepareStatement(
                "SELECT answer,result,attempted_at FROM mistake_retries WHERE mistake_id=? ORDER BY"
                    + " id DESC")) {
      s.setLong(1, mistakeId);
      try (var r = s.executeQuery()) {
        while (r.next())
          list.add(new Retry(r.getString(1), r.getString(2), Instant.parse(r.getString(3))));
      }
    }
    return List.copyOf(list);
  }

  public List<SavedMistake> mistakes() throws SQLException {
    var list = new ArrayList<SavedMistake>();
    try (var c = open();
        var s = c.createStatement();
        var r =
            s.executeQuery(
                """
                SELECT m.*, COALESCE(t.result,'NOT_TRIED') AS latest_result,
                       (SELECT COUNT(*) FROM mistake_retries x WHERE x.mistake_id=m.id) AS attempts
                FROM tracked_mistakes m
                LEFT JOIN mistake_retries t ON t.id=(SELECT MAX(x.id) FROM mistake_retries x WHERE x.mistake_id=m.id)
                ORDER BY CASE WHEN COALESCE(t.result,'NOT_TRIED')='CORRECT' THEN 1 ELSE 0 END,
                         CASE WHEN t.result='CORRECT' THEN t.attempted_at ELSE m.created_at END,
                         m.id
                """)) {
      while (r.next())
        list.add(
            new SavedMistake(
                r.getLong("id"),
                r.getLong("assignment_id"),
                r.getString("assignment_title"),
                r.getString("question"),
                r.getString("topic"),
                r.getString("reason"),
                r.getString("original_answer"),
                r.getString("explanation"),
                r.getString("improvement"),
                r.getString("latest_result"),
                r.getInt("attempts"),
                r.getString("pdf_sources")));
    }
    return List.copyOf(list);
  }
}
