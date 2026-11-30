package ca.uwindsor.studyplanner.grade.storage;

import ca.uwindsor.studyplanner.grade.model.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Local UTF-8 TSV file. Text is Base64 encoded so tabs/newlines cannot damage rows. */
public final class LocalStorage {
    private final Path folder;
    private final Path file;
    private static final String HEADER = "GRADE_WHATIF_APP\t1";
    public LocalStorage() { this(Path.of(System.getProperty("user.home"), ".final-grade-whatif-calculator")); }
    public LocalStorage(Path folder) { this.folder = folder; this.file = folder.resolve("planner-data.tsv"); }
    public Path file() { return file; }
    public Path backupFolder() { return folder.resolve("backups"); }

    public PlannerData load() throws IOException {
        PlannerData data = new PlannerData();
        if (!Files.exists(file)) return data;
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).equals(HEADER)) throw new IOException("Unsupported or damaged save file: " + file);
        try {
            for (int i=1;i<lines.size();i++) {
                if (lines.get(i).isBlank()) continue;
                String[] f = lines.get(i).split("\t", -1);
                switch (f[0]) {
                    case "COURSE" -> {
                        require(f,3); data.courses().add(new Course(f[1],decode(f[2])));
                    }
                    case "ASSESSMENT" -> {
                        require(f,7);
                        data.assessments().add(new Assessment(f[1],f[2],decode(f[3]),decode(f[4]),
                            Double.parseDouble(f[5]),f[6].equals("-") ? null : Double.valueOf(f[6])));
                    }
                    case "SCENARIO" -> {
                        require(f,7);
                        Map<String,Double> preds = new LinkedHashMap<>();
                        if (!f[6].isEmpty()) for (String pair : f[6].split(",")) {
                            String[] parts = pair.split("=", -1);
                            if (parts.length != 2) throw new IllegalArgumentException("Invalid prediction.");
                            preds.put(parts[0],Double.valueOf(parts[1]));
                        }
                        data.scenarios().add(new GradeScenario(f[1],f[2],decode(f[3]),Double.parseDouble(f[4]),
                            LocalDateTime.parse(f[5]),preds));
                    }
                    default -> throw new IllegalArgumentException("Unknown row type " + f[0]);
                }
            }
            Set<String> courseIds = new HashSet<>();
            for (Course c: data.courses()) if (!courseIds.add(c.id())) throw new IllegalArgumentException("Duplicate course ID");
            Set<String> assessmentIds = new HashSet<>();
            for (Assessment a:data.assessments()) {
                if (!courseIds.contains(a.courseId()) || !assessmentIds.add(a.id())) throw new IllegalArgumentException("Invalid assessment reference");
            }
            Set<String> scenarioIds = new HashSet<>();
            for (GradeScenario s:data.scenarios()) {
                if (!courseIds.contains(s.courseId()) || !scenarioIds.add(s.id())) throw new IllegalArgumentException("Invalid scenario reference");
            }
        } catch (RuntimeException e) {
            throw new IOException("Could not read save file (line format or value issue): " + e.getMessage(),e);
        }
        return data;
    }
    public void save(PlannerData data) throws IOException {
        Files.createDirectories(folder);
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        for (Course c:data.courses()) lines.add(String.join("\t","COURSE",c.id(),encode(c.name())));
        for (Assessment a:data.assessments()) lines.add(String.join("\t","ASSESSMENT",a.id(),a.courseId(),
            encode(a.name()),encode(a.category()),Double.toString(a.weight()),a.actualGrade()==null?"-":Double.toString(a.actualGrade())));
        for (GradeScenario s:data.scenarios()) {
            List<String> preds = new ArrayList<>();
            for (Map.Entry<String,Double> e:s.predictions().entrySet()) preds.add(e.getKey()+"="+e.getValue());
            lines.add(String.join("\t","SCENARIO",s.id(),s.courseId(),encode(s.name()),Double.toString(s.targetGrade()),
                s.createdAt().toString(),String.join(",",preds)));
        }
        Path temp = Files.createTempFile(folder,".planner-", ".tmp");
        try {
            Files.write(temp,lines, StandardCharsets.UTF_8);
            try { Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
    /** Call before any destructive edit. A backup is made only when a save already exists. */
    public Path backup() throws IOException {
        if (!Files.exists(file)) return null;
        Files.createDirectories(backupFolder());
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path backup = backupFolder().resolve("planner-data-"+date+"-"+UUID.randomUUID().toString().substring(0,8)+".tsv");
        return Files.copy(file,backup);
    }
    private static void require(String[] fields,int expected) {
        if(fields.length!=expected)throw new IllegalArgumentException("Wrong number of fields");
    }
    private static String encode(String s) {return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    private static String decode(String s) {return new String(Base64.getUrlDecoder().decode(s),StandardCharsets.UTF_8);}
}
