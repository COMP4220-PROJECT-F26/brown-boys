package ca.uwindsor.studyplanner.mockexam.storage;

import ca.uwindsor.studyplanner.mockexam.model.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Small local store, kept separate from Study Plan Rescue's data. */
public final class LocalStorage {
    private static final String HEADER = "TIMED_MOCK_EXAMS\t1";
    private final Path file;

    public LocalStorage(Path file) { this.file = Objects.requireNonNull(file); }
    public static LocalStorage defaultStorage() {
        return new LocalStorage(Path.of(System.getProperty("user.home"),
                ".timed-mock-exam-planner", "planner-data.tsv"));
    }
    public Path path() { return file; }

    private static String encode(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
    private static String decode(String text) {
        return new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8);
    }
    private static String timestamp(Instant date) { return date == null ? "-" : date.toString(); }
    private static Instant instant(String text) { return "-".equals(text) ? null : Instant.parse(text); }

    public PlannerData load() throws IOException {
        if (!Files.exists(file)) return new PlannerData(List.of(), List.of());
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !HEADER.equals(lines.get(0))) {
            throw new IOException("Unrecognized data file. No changes were made: " + file);
        }
        List<MockExam> exams = new ArrayList<>();
        List<ExamAttempt> attempts = new ArrayList<>();
        Set<String> examIds = new HashSet<>();
        Set<String> attemptIds = new HashSet<>();
        for (int i=1; i<lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;
            try {
                String[] p = line.split("\t", -1);
                if (p[0].equals("EXAM") && (p.length == 8 || p.length == 9)) {
                    if (p.length == 9 && !p[8].equals("true") && !p[8].equals("false")) {
                        throw new IllegalArgumentException("Invalid start-time flag");
                    }
                    MockExam exam = new MockExam(p[1], decode(p[2]), decode(p[3]),
                            LocalDateTime.parse(p[4]), Integer.parseInt(p[5]),
                            Integer.parseInt(p[6]), Integer.parseInt(p[7]),
                            p.length == 8 || Boolean.parseBoolean(p[8]));
                    if (!examIds.add(exam.id())) throw new IllegalArgumentException("Duplicate exam ID");
                    exams.add(exam);
                } else if (p[0].equals("ATTEMPT") && p.length == 10) {
                    ExamAttempt a = new ExamAttempt(p[1], p[2], AttemptStatus.valueOf(p[3]),
                            Instant.parse(p[4]), instant(p[5]), Long.parseLong(p[6]),
                            Integer.parseInt(p[7]), "-".equals(p[8]) ? null : Integer.parseInt(p[8]),
                            instant(p[9]));
                    if (!attemptIds.add(a.id())) throw new IllegalArgumentException("Duplicate attempt ID");
                    attempts.add(a);
                } else throw new IllegalArgumentException("Invalid data record");
            } catch (RuntimeException ex) {
                throw new IOException("Could not read line " + (i + 1) + " of " + file + ": " + ex.getMessage(), ex);
            }
        }
        for (ExamAttempt attempt : attempts) {
            if (!examIds.contains(attempt.examId())) {
                throw new IOException("An attempt refers to a missing exam. No changes were made.");
            }
        }
        return new PlannerData(exams, attempts);
    }

    public void save(PlannerData data) throws IOException {
        Path directory = file.toAbsolutePath().getParent();
        if (directory != null) Files.createDirectories(directory);
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        for (MockExam e : data.exams()) {
            lines.add(String.join("\t", "EXAM", e.id(), encode(e.course()), encode(e.title()),
                    e.scheduledFor().toString(), String.valueOf(e.durationMinutes()),
                    String.valueOf(e.questionCount()), String.valueOf(e.targetPercent()),
                    String.valueOf(e.hasScheduledTime())));
        }
        for (ExamAttempt a : data.attempts()) {
            lines.add(String.join("\t", "ATTEMPT", a.id(), a.examId(), a.status().name(),
                    timestamp(a.startedAt()), timestamp(a.runningSince()),
                    String.valueOf(a.savedElapsedSeconds()), String.valueOf(a.answered()),
                    a.correct() == null ? "-" : a.correct().toString(), timestamp(a.finishedAt())));
        }
        Path tmp = Files.createTempFile(directory, "mockexam-", ".tmp");
        try {
            Files.write(tmp, lines, StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(tmp); }
    }

    /** Only used before an explicitly confirmed destructive action. */
    public Path backup() throws IOException {
        if (!Files.exists(file)) return null;
        Path dir = file.toAbsolutePath().getParent().resolve("backups");
        Files.createDirectories(dir);
        Path backup = dir.resolve("planner-before-delete-" +
                java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault())
                        .format(Instant.now()) + "-" + UUID.randomUUID().toString().substring(0, 8) + ".tsv");
        return Files.copy(file, backup);
    }
}
