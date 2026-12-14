package com.studyplanner;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class PlanRepository {

    public enum Status { PLANNED, COMPLETED, MISSED }

    public record SavedSession(
            long id, StudyPlanner.Session session, Status status) {}

    public record SavedPlan(
            Instant generatedAt,
            boolean stale,
            List<SavedSession> sessions,
            List<StudyPlanner.Shortfall> shortfalls) {

        public SavedPlan {
            sessions = List.copyOf(sessions);
            shortfalls = List.copyOf(shortfalls);
        }
    }

    private static final String TASK_FIELDS =
            "exam_id, topic_id, exam_name, topic_name, exam_date, "
            + "confidence, remaining_minutes";

    private static final String TASK_SCHEMA = """
            exam_id INTEGER NOT NULL,
            topic_id INTEGER NOT NULL,
            exam_name TEXT NOT NULL,
            topic_name TEXT NOT NULL,
            exam_date TEXT NOT NULL,
            confidence INTEGER NOT NULL CHECK(confidence BETWEEN 1 AND 5),
            remaining_minutes INTEGER NOT NULL CHECK(remaining_minutes >= 0)
            """;

    private final String databaseUrl;

    public PlanRepository(Path file) throws SQLException {
        databaseUrl = "jdbc:sqlite:" + file.toAbsolutePath();

        try (Connection connection = open();
             Statement statement = connection.createStatement()) {

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS study_plan_state (
                        singleton INTEGER PRIMARY KEY CHECK(singleton = 1),
                        generated_at TEXT NOT NULL,
                        dirty INTEGER NOT NULL CHECK(dirty IN (0, 1))
                    )
                    """);

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS study_plan_sessions ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + TASK_SCHEMA
                    + ", starts_at TEXT NOT NULL, "
                    + "minutes INTEGER NOT NULL CHECK(minutes > 0), "
                    + "status TEXT NOT NULL DEFAULT 'PLANNED' "
                    + "CHECK(status IN ('PLANNED','COMPLETED','MISSED')))");

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS study_plan_shortfalls ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + TASK_SCHEMA
                    + ", minutes INTEGER NOT NULL CHECK(minutes > 0))");

            statement.executeUpdate("""
                    CREATE TRIGGER IF NOT EXISTS topic_estimate_keeps_completed
                    BEFORE UPDATE OF required_minutes ON topics
                    WHEN NEW.required_minutes < (
                        SELECT COALESCE(SUM(minutes), 0)
                        FROM study_plan_sessions
                        WHERE topic_id = OLD.id AND status = 'COMPLETED'
                    )
                    BEGIN
                        SELECT RAISE(ABORT,
                            'Study estimate cannot be below completed minutes.');
                    END;
                    """);

            for (String table : List.of(
                    "exams", "topics", "study_days", "availability_slots")) {
                for (String event : List.of("INSERT", "UPDATE", "DELETE")) {
                    statement.executeUpdate("""
                            CREATE TRIGGER IF NOT EXISTS plan_dirty_%s_%s
                            AFTER %s ON %s
                            BEGIN
                                UPDATE study_plan_state
                                SET dirty = 1 WHERE singleton = 1;
                            END;
                            """.formatted(table, event, event, table));
                }
            }

            for (String table : List.of("exams", "topics")) {
                String column = table.equals("exams") ? "exam_id" : "topic_id";

                statement.executeUpdate("DROP TRIGGER IF EXISTS plan_cleanup_" + table);
                statement.executeUpdate("""
                        CREATE TRIGGER IF NOT EXISTS plan_cleanup_%s
                        AFTER DELETE ON %s
                        BEGIN
                            DELETE FROM study_plan_sessions
                            WHERE %s = OLD.id AND status = 'PLANNED';

                            DELETE FROM study_plan_shortfalls
                            WHERE %s = OLD.id;
                        END;
                        """.formatted(table, table, column, column));
            }
        }
    }

    public boolean markCompleted(long id) throws SQLException {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE study_plan_sessions
                     SET status = 'COMPLETED'
                     WHERE id = ? AND status = 'PLANNED'
                       AND EXISTS (
                           SELECT 1 FROM study_plan_state
                           WHERE singleton = 1 AND dirty = 0
                       )
                     """)) {
            statement.setLong(1, id);
            return statement.executeUpdate() == 1;
        }
    }

    private Connection open() throws SQLException {
        return Database.open(databaseUrl);
    }

    public void replace(StudyPlanner.Plan plan, Instant generatedAt)
            throws SQLException {

        try (Connection connection = open()) {
            connection.setAutoCommit(false);

            try {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("""
                            DELETE FROM study_plan_sessions
                            WHERE status = 'PLANNED'
                            """);
                    statement.executeUpdate("DELETE FROM study_plan_shortfalls");
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO study_plan_sessions ("
                        + TASK_FIELDS + ", starts_at, minutes) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {

                    for (var session : plan.sessions()) {
                        writeTask(statement, session.task());
                        statement.setString(8, session.start().toString());
                        statement.setInt(9, session.minutes());
                        statement.executeUpdate();
                    }
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO study_plan_shortfalls ("
                        + TASK_FIELDS + ", minutes) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {

                    for (var shortfall : plan.shortfalls()) {
                        writeTask(statement, shortfall.task());
                        statement.setInt(8, shortfall.minutes());
                        statement.executeUpdate();
                    }
                }

                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO study_plan_state(singleton, generated_at, dirty)
                        VALUES (1, ?, 0)
                        ON CONFLICT(singleton) DO UPDATE SET
                            generated_at = excluded.generated_at,
                            dirty = 0
                        """)) {
                    statement.setString(1, generatedAt.toString());
                    statement.executeUpdate();
                }

                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        }
    }

    public Optional<SavedPlan> read() throws SQLException {
        try (Connection connection = open()) {
            Instant generatedAt;
            boolean stale;

            try (Statement statement = connection.createStatement();
                 ResultSet results = statement.executeQuery(
                         "SELECT generated_at, dirty FROM study_plan_state "
                         + "WHERE singleton = 1")) {

                if (!results.next()) {
                    return Optional.empty();
                }

                generatedAt = Instant.parse(results.getString("generated_at"));
                stale = results.getInt("dirty") != 0;
            }

            List<SavedSession> sessions = new ArrayList<>();
            List<StudyPlanner.Shortfall> shortfalls = new ArrayList<>();

            try (Statement statement = connection.createStatement();
                 ResultSet results = statement.executeQuery(
                         "SELECT * FROM study_plan_sessions ORDER BY starts_at, id")) {

                while (results.next()) {
                    sessions.add(new SavedSession(
                            results.getLong("id"),
                            new StudyPlanner.Session(
                                    readTask(results),
                                    LocalDateTime.parse(results.getString("starts_at")),
                                    results.getInt("minutes")),
                            Status.valueOf(results.getString("status"))));
                }
            }

            try (Statement statement = connection.createStatement();
                 ResultSet results = statement.executeQuery("""
                         SELECT * FROM study_plan_shortfalls
                         ORDER BY exam_date, exam_id, confidence, topic_id
                         """)) {

                while (results.next()) {
                    shortfalls.add(new StudyPlanner.Shortfall(
                            readTask(results), results.getInt("minutes")));
                }
            }

            return Optional.of(new SavedPlan(
                    generatedAt, stale, sessions, shortfalls));
        }
    }

    private static void writeTask(
            PreparedStatement statement, StudyPlanner.Task task)
            throws SQLException {

        statement.setLong(1, task.examId());
        statement.setLong(2, task.topicId());
        statement.setString(3, task.examName());
        statement.setString(4, task.topicName());
        statement.setString(5, task.examDate().toString());
        statement.setInt(6, task.confidence());
        statement.setInt(7, task.remainingMinutes());
    }

    private static StudyPlanner.Task readTask(ResultSet results)
            throws SQLException {

        return new StudyPlanner.Task(
                results.getLong("exam_id"),
                results.getLong("topic_id"),
                results.getString("exam_name"),
                results.getString("topic_name"),
                LocalDate.parse(results.getString("exam_date")),
                results.getInt("confidence"),
                results.getInt("remaining_minutes"));
    }
}
