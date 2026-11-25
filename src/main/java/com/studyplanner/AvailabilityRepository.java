package com.studyplanner;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

public final class AvailabilityRepository {

    private final String databaseUrl;

    public record SavedSlot(long id, AvailabilitySlot slot) {}

    public AvailabilityRepository(Path databaseFile) throws SQLException {
        databaseUrl = "jdbc:sqlite:" + databaseFile.toAbsolutePath();

        try (Connection connection = open();
             Statement statement = connection.createStatement()) {

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS study_days (
                        study_date TEXT PRIMARY KEY NOT NULL,
                        daily_limit INTEGER NOT NULL CHECK(daily_limit >= 0)
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS availability_slots (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        study_date TEXT NOT NULL,
                        start_minute INTEGER NOT NULL
                            CHECK(start_minute BETWEEN 0 AND 1439),
                        end_minute INTEGER NOT NULL
                            CHECK(end_minute BETWEEN 1 AND 1439
                                  AND end_minute > start_minute),
                        FOREIGN KEY(study_date)
                            REFERENCES study_days(study_date) ON DELETE CASCADE
                    )
                    """);

            statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS availability_by_date
                    ON availability_slots(study_date, start_minute)
                    """);

            statement.executeUpdate("""
                    CREATE TRIGGER IF NOT EXISTS availability_no_overlap_insert
                    BEFORE INSERT ON availability_slots
                    WHEN EXISTS (
                        SELECT 1 FROM availability_slots
                        WHERE study_date = NEW.study_date
                          AND start_minute < NEW.end_minute
                          AND end_minute > NEW.start_minute
                    )
                    BEGIN
                        SELECT RAISE(
                            ABORT, 'Availability overlaps an existing slot.');
                    END;
                    """);
        }
    }

    private Connection open() throws SQLException {
        return Database.open(databaseUrl);
    }

    public void saveLimit(DailyStudyLimit limit) throws SQLException {
        String sql = """
                INSERT INTO study_days(study_date, daily_limit)
                VALUES (?, ?)
                ON CONFLICT(study_date)
                DO UPDATE SET daily_limit = excluded.daily_limit
                """;

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, limit.date().toString());
            statement.setInt(2, limit.minutes());
            statement.executeUpdate();
        }
    }

    public List<DailyStudyLimit> findLimits() throws SQLException {
        List<DailyStudyLimit> limits = new ArrayList<>();

        try (Connection connection = open();
             Statement statement = connection.createStatement();
             ResultSet results = statement.executeQuery("""
                     SELECT study_date, daily_limit
                     FROM study_days ORDER BY study_date
                     """)) {

            while (results.next()) {
                limits.add(new DailyStudyLimit(
                        LocalDate.parse(results.getString("study_date")),
                        results.getInt("daily_limit")));
            }
        }

        return List.copyOf(limits);
    }

    public long addSlot(AvailabilitySlot slot) throws SQLException {
        try (Connection connection = open()) {
            return insertSlot(connection, slot);
        }
    }

    /** Save the window and any new limit together, so a rejected overlap changes neither. */
    public long saveWindow(AvailabilitySlot slot, Integer requestedLimit) throws SQLException {
        if (requestedLimit != null) new DailyStudyLimit(slot.date(), requestedLimit);
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                Integer existingLimit = null;
                try (PreparedStatement query = connection.prepareStatement(
                        "SELECT daily_limit FROM study_days WHERE study_date = ?")) {
                    query.setString(1, slot.date().toString());
                    try (ResultSet result = query.executeQuery()) {
                        if (result.next()) existingLimit = result.getInt(1);
                    }
                }
                int limit = requestedLimit != null ? requestedLimit
                        : existingLimit != null ? existingLimit : slot.minutes();
                if (requestedLimit != null || existingLimit == null) {
                    try (PreparedStatement update = connection.prepareStatement("""
                            INSERT INTO study_days(study_date, daily_limit) VALUES (?, ?)
                            ON CONFLICT(study_date) DO UPDATE SET daily_limit = excluded.daily_limit
                            """)) {
                        update.setString(1, slot.date().toString());
                        update.setInt(2, limit);
                        update.executeUpdate();
                    }
                }
                long id = insertSlot(connection, slot);
                connection.commit();
                return id;
            } catch (SQLException | RuntimeException exception) {
                try { connection.rollback(); }
                catch (SQLException rollback) { exception.addSuppressed(rollback); }
                throw exception;
            }
        }
    }

    public boolean deleteSlot(long id, LocalDate date) throws SQLException {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM availability_slots WHERE id = ? AND study_date = ?")) {
            statement.setLong(1, id);
            statement.setString(2, date.toString());
            return statement.executeUpdate() == 1;
        }
    }

    private static long insertSlot(Connection connection, AvailabilitySlot slot) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO availability_slots(study_date, start_minute, end_minute)
                VALUES (?, ?, ?)
                """)) {
            statement.setString(1, slot.date().toString());
            statement.setInt(2, minuteOfDay(slot.start()));
            statement.setInt(3, minuteOfDay(slot.end()));
            statement.executeUpdate();
            try (Statement query = connection.createStatement();
                 ResultSet result = query.executeQuery("SELECT last_insert_rowid()")) {
                if (!result.next()) throw new SQLException("Could not read the saved slot ID.");
                return result.getLong(1);
            }
        }
    }

    public List<SavedSlot> findSlots(LocalDate date) throws SQLException {
        List<SavedSlot> slots = new ArrayList<>();

        String sql = """
                SELECT id, start_minute, end_minute
                FROM availability_slots
                WHERE study_date = ?
                ORDER BY start_minute, id
                """;

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, date.toString());

            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    slots.add(new SavedSlot(
                            results.getLong("id"),
                            new AvailabilitySlot(
                                    date,
                                    timeOfDay(results.getInt("start_minute")),
                                    timeOfDay(results.getInt("end_minute")))));
                }
            }
        }

        return List.copyOf(slots);
    }

    private static int minuteOfDay(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    private static LocalTime timeOfDay(int minutes) {
        return LocalTime.of(minutes / 60, minutes % 60);
    }
}
