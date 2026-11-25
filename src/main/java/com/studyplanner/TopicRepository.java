package com.studyplanner;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class TopicRepository {

    private final String databaseUrl;

    public record SavedTopic(
            long id, long examId, String name,
            int confidence, int requiredMinutes) {}

    public TopicRepository(Path databaseFile) throws SQLException {
        databaseUrl = "jdbc:sqlite:" + databaseFile.toAbsolutePath();

        try (Connection connection = open();
             Statement statement = connection.createStatement()) {

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS topics (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        exam_id INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        confidence INTEGER NOT NULL
                            CHECK(confidence BETWEEN 1 AND 5),
                        required_minutes INTEGER NOT NULL
                            CHECK(required_minutes > 0),
                        FOREIGN KEY(exam_id)
                            REFERENCES exams(id) ON DELETE CASCADE
                    )
                    """);

            statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS topics_exam_id
                    ON topics(exam_id)
                    """);
        }
    }

    private Connection open() throws SQLException {
        return Database.open(databaseUrl);
    }

    public long save(Topic topic) throws SQLException {
        String sql = """
                INSERT INTO topics
                    (exam_id, name, confidence, required_minutes)
                VALUES (?, ?, ?, ?)
                """;

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, topic.getExamId());
            statement.setString(2, topic.getName());
            statement.setInt(3, topic.getConfidence());
            statement.setInt(4, topic.getRequiredMinutes());
            statement.executeUpdate();

            try (Statement idStatement = connection.createStatement();
                 ResultSet result = idStatement.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (!result.next()) {
                    throw new SQLException("Could not read the saved topic ID.");
                }

                return result.getLong(1);
            }
        }
    }


    public boolean update(long id, Topic topic) throws SQLException {
        String sql = """
                UPDATE topics
                SET name = ?, confidence = ?, required_minutes = ?
                WHERE id = ? AND exam_id = ?
                """;

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, topic.getName());
            statement.setInt(2, topic.getConfidence());
            statement.setInt(3, topic.getRequiredMinutes());
            statement.setLong(4, id);
            statement.setLong(5, topic.getExamId());

            return statement.executeUpdate() == 1;
        }
    }

    public boolean delete(long id, long examId) throws SQLException {
        String sql = "DELETE FROM topics WHERE id = ? AND exam_id = ?";

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, id);
            statement.setLong(2, examId);

            return statement.executeUpdate() == 1;
        }
    }

    public List<SavedTopic> findByExam(long examId) throws SQLException {
        List<SavedTopic> topics = new ArrayList<>();

        String sql = """
                SELECT id, exam_id, name, confidence, required_minutes
                FROM topics
                WHERE exam_id = ?
                ORDER BY id
                """;

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, examId);

            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    topics.add(new SavedTopic(
                            results.getLong("id"),
                            results.getLong("exam_id"),
                            results.getString("name"),
                            results.getInt("confidence"),
                            results.getInt("required_minutes")));
                }
            }
        }

        return List.copyOf(topics);
    }
}
