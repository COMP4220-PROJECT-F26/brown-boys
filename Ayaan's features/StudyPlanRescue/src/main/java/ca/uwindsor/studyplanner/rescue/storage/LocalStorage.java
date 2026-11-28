package ca.uwindsor.studyplanner.rescue.storage;

import ca.uwindsor.studyplanner.rescue.model.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Simple local persistence; no database server or external library needed. */
public final class LocalStorage {
    public static final Path DEFAULT_FILE = Path.of(System.getProperty("user.home"),
            ".study-plan-rescue", "planner-data.tsv");
    private LocalStorage() {}

    public static void save(Path file, PlannerState state) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        List<String> lines = new ArrayList<>();
        lines.add("# Study Plan Rescue v4 (v3-compatible; tab-separated; names encoded as base64 UTF-8)");
        lines.add("OPT\tchunk\t" + state.chunkMinutes);
        for (DayOfWeek day : DayOfWeek.values()) {
            Availability a = state.availability.get(day);
            if (a != null) lines.add("AVAIL\t" + day + "\t" + a.start() + "\t" + a.end() + "\t" + a.enabled());
        }
        for (WorkItem w : state.work) {
            lines.add(String.join("\t", "TASK", w.id(), encode(w.course()), encode(w.topic()),
                    w.examDate().toString(), Integer.toString(w.targetMinutes()), Integer.toString(w.confidence())));
        }
        for (StudySession s : state.sessions) {
            lines.add(String.join("\t", "SESSION", s.id(), s.workId(), s.startsAt().toString(),
                    Integer.toString(s.minutes()), s.status().name(), Boolean.toString(s.rescueGenerated()), s.sourceMissedSessionId()));
        }
        Path absolute = file.toAbsolutePath();
        Path temporary = Files.createTempFile(absolute.getParent(), "rescue-", ".tmp");
        try {
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static PlannerState load(Path file) throws IOException {
        PlannerState state = new PlannerState();
        if (!Files.exists(file)) return state;
        try {
            int lineNumber = 0;
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                lineNumber++;
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split("\t", -1);
                switch (f[0]) {
                    case "OPT" -> {
                        requireLength(f, 3); if (!f[1].equals("chunk")) throw new IllegalArgumentException("Unknown option");
                        state.chunkMinutes = Integer.parseInt(f[2]);
                    }
                    case "AVAIL" -> {
                        requireLength(f, 5);
                        DayOfWeek day = DayOfWeek.valueOf(f[1]);
                        state.availability.put(day, new Availability(day, LocalTime.parse(f[2]),
                                LocalTime.parse(f[3]), Boolean.parseBoolean(f[4])));
                    }
                    case "TASK" -> {
                        requireLength(f, 7);
                        state.work.add(new WorkItem(f[1], decode(f[2]), decode(f[3]),
                                LocalDate.parse(f[4]), Integer.parseInt(f[5]), Integer.parseInt(f[6])));
                    }
                    case "SESSION" -> {
                        // Legacy v1/v2 sessions have 7 fields. v3 adds the optional source
                        // missed-session ID so selected rescues remain idempotent after restart.
                        if (f.length != 7 && f.length != 8) {
                            throw new IllegalArgumentException("Expected 7 or 8 session fields");
                        }
                        state.sessions.add(new StudySession(f[1], f[2], LocalDateTime.parse(f[3]),
                                Integer.parseInt(f[4]), SessionStatus.valueOf(f[5]),
                                Boolean.parseBoolean(f[6]), f.length == 8 ? f[7] : ""));
                    }
                    default -> throw new IllegalArgumentException("Unknown record: " + f[0]);
                }
            }
        } catch (RuntimeException exception) {
            throw new IOException("Could not read the saved planner file: " + exception.getMessage(), exception);
        }
        Set<String> workIds = new HashSet<>();
        for (WorkItem w : state.work) if (!workIds.add(w.id())) throw new IOException("Duplicate task ID in save file.");
        Set<String> sessionIds = new HashSet<>();
        for (StudySession s : state.sessions) {
            if (!workIds.contains(s.workId()) || !sessionIds.add(s.id())) {
                throw new IOException("Invalid session reference or duplicate ID in save file.");
            }
        }
        if (state.chunkMinutes < 5 || state.chunkMinutes > 240 || state.chunkMinutes % 5 != 0) {
            throw new IOException("Invalid session length in save file.");
        }
        return state;
    }

    private static void requireLength(String[] f, int expected) {
        if (f.length != expected) throw new IllegalArgumentException("Expected " + expected + " fields");
    }
    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
