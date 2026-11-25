package com.studyplanner;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class ExamRepository {

    private final String databaseUrl;

    public record SavedExam(long id, String name, LocalDate examDate) {}

    public ExamRepository(Path databaseFile) throws SQLException {
        databaseUrl = "jdbc:sqlite:" + databaseFile.toAbsolutePath();

        try (Connection connection = open();
             Statement statement = connection.createStatement()) {

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS exams (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        name TEXT NOT NULL,
                        exam_date TEXT NOT NULL
                    )
                    """);
        }
    }

    private Connection open() throws SQLException {
        return Database.open(databaseUrl);
    }

    public long save(Exam exam) throws SQLException {
        String sql = "INSERT INTO exams (name, exam_date) VALUES (?, ?)";

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, exam.getName());
            statement.setString(2, exam.getExamDate().toString());
            statement.executeUpdate();

            try (Statement idStatement = connection.createStatement();
                 ResultSet result = idStatement.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (!result.next()) {
                    throw new SQLException("Could not read the saved exam ID.");
                }

                return result.getLong(1);
            }
        }
    }

    public boolean update(long id, Exam exam) throws SQLException {
        String sql = """
                UPDATE exams
                SET name = ?, exam_date = ?
                WHERE id = ?
                """;

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, exam.getName());
            statement.setString(2, exam.getExamDate().toString());
            statement.setLong(3, id);

            return statement.executeUpdate() == 1;
        }
    }

    public boolean delete(long id) throws SQLException {
        String sql = "DELETE FROM exams WHERE id = ?";

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, id);

            return statement.executeUpdate() == 1;
        }
    }

    public List<SavedExam> findAll() throws SQLException {
        List<SavedExam> exams = new ArrayList<>();

        String sql = """
                SELECT id, name, exam_date
                FROM exams
                ORDER BY exam_date, id
                """;

        try (Connection connection = open();
             Statement statement = connection.createStatement();
             ResultSet results = statement.executeQuery(sql)) {

            while (results.next()) {
                exams.add(new SavedExam(
                        results.getLong("id"),
                        results.getString("name"),
                        LocalDate.parse(results.getString("exam_date"))));
            }
        }

        return List.copyOf(exams);
    }
}
