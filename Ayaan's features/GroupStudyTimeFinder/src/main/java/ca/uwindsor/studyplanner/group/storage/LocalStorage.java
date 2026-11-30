package ca.uwindsor.studyplanner.group.storage;

import ca.uwindsor.studyplanner.group.model.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/** Plain-text local file. Text fields are base64 encoded to avoid tabs/newlines corrupting a record. */
public final class LocalStorage {
    private final Path file;
    private static final String HEADER="GROUP_STUDY_V1";
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    public LocalStorage() { this(Path.of(System.getProperty("user.home"),".group-study-time-finder","planner-data.tsv")); }
    public LocalStorage(Path file) { this.file=file; }
    public Path path() { return file; }
    private static String enc(String text) { return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8)); }
    private static String dec(String text) { return new String(Base64.getUrlDecoder().decode(text),StandardCharsets.UTF_8); }

    public PlannerData load() throws IOException {
        if(!Files.exists(file)) return PlannerData.empty();
        List<String> lines=Files.readAllLines(file,StandardCharsets.UTF_8);
        if(lines.isEmpty() || !HEADER.equals(lines.get(0))) throw new IOException("Unrecognized save-file format: " + file);
        List<StudyGroup> groups=new ArrayList<>(); List<Member> members=new ArrayList<>();
        List<AvailabilitySlot> availability=new ArrayList<>(); List<GroupSession> sessions=new ArrayList<>();
        for(int i=1;i<lines.size();i++) {
            String line=lines.get(i);
            if(line.isBlank()) continue;
            try {
                String[] p=line.split("\t",-1);
                switch(p[0]) {
                    case "MEMBER" -> { if(p.length!=3) throw new IllegalArgumentException("MEMBER columns"); members.add(new Member(p[1],dec(p[2]))); }
                    case "GROUP" -> { if(p.length!=5) throw new IllegalArgumentException("GROUP columns"); groups.add(new StudyGroup(p[1],dec(p[2]),dec(p[3]),ids(p[4]))); }
                    case "AVAIL" -> { if(p.length!=6) throw new IllegalArgumentException("AVAIL columns"); availability.add(new AvailabilitySlot(p[1],p[2],DayOfWeek.valueOf(p[3]),LocalTime.parse(p[4]),LocalTime.parse(p[5]))); }
                    case "SESSION" -> { if(p.length!=9) throw new IllegalArgumentException("SESSION columns"); sessions.add(new GroupSession(p[1],p[2],dec(p[3]),LocalDate.parse(p[4]),LocalTime.parse(p[5]),Integer.parseInt(p[6]),ids(p[7]),SessionStatus.valueOf(p[8]))); }
                    default -> throw new IllegalArgumentException("Unknown record " + p[0]);
                }
            } catch(RuntimeException e) { throw new IOException("Couldn't read save-file line " +(i+1)+". No data was changed.",e); }
        }
        return new PlannerData(groups,members,availability,sessions);
    }
    private static List<String> ids(String text) {return text.isBlank()?List.of():Arrays.asList(text.split(","));}
    private static String joinedIds(List<String> ids) { return String.join(",",ids); }
    public void save(PlannerData data) throws IOException {
        Files.createDirectories(file.getParent());
        List<String> lines=new ArrayList<>(); lines.add(HEADER);
        for(Member m:data.members()) lines.add(String.join("\t","MEMBER",m.id(),enc(m.name())));
        for(StudyGroup g:data.groups()) lines.add(String.join("\t","GROUP",g.id(),enc(g.name()),enc(g.course()),joinedIds(g.memberIds())));
        for(AvailabilitySlot a:data.availability()) lines.add(String.join("\t","AVAIL",a.id(),a.memberId(),a.day().name(),a.start().toString(),a.end().toString()));
        for(GroupSession s:data.sessions()) lines.add(String.join("\t","SESSION",s.id(),s.groupId(),enc(s.topic()),s.date().toString(),s.start().toString(),Integer.toString(s.minutes()),joinedIds(s.memberIds()),s.status().name()));
        Path temp=Files.createTempFile(file.getParent(),"group-study-", ".tmp");
        try {
            Files.write(temp,lines,StandardCharsets.UTF_8);
            try {Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e) {Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temp);}
    }
    /** Copy the current on-disk state before destructive actions. Returns null only if no save exists. */
    public Path backup() throws IOException {
        if(!Files.exists(file)) return null;
        Path directory=file.getParent().resolve("backups"); Files.createDirectories(directory);
        Path backup=directory.resolve("planner-before-change-"+STAMP.format(LocalDateTime.now())+"-"+UUID.randomUUID().toString().substring(0,8)+".tsv");
        Files.copy(file,backup);
        return backup;
    }
}
