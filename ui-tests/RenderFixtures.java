import com.studyplanner.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

class RenderFixtures {
    public static void main(String[] args) throws Exception {
        var output = Path.of(args[0]); Files.createDirectories(output);
        var database = Files.createTempDirectory("guided-ui-fixture").resolve("test.db");
        var clock = Clock.fixed(Instant.parse("2030-11-18T09:00:00Z"), ZoneOffset.UTC);
        var exams = new ExamRepository(database);
        var topics = new TopicRepository(database);
        var availability = new AvailabilityRepository(database);
        var plans = new PlanRepository(database);
        var view = new AppView(exams, topics, availability, plans, clock);
        Files.writeString(output.resolve("empty.html"), view.examError(""));
        long exam = exams.save(new Exam("Calculus", LocalDate.of(2030,12,16), clock));
        long topic = topics.save(new Topic(exam, "Derivatives", 2, 90));
        exams.save(new Exam("Physics", LocalDate.of(2030,12,20), clock));
        availability.saveWindow(new AvailabilitySlot(LocalDate.of(2030,11,19), LocalTime.of(10,0), LocalTime.of(12,0)), 30);
        var service = new PlanningService(exams,topics,availability,plans,clock);
        service.complete(service.generate().sessions().get(0).id());
        Files.writeString(output.resolve("saved.html"), view.examError(""));
        Files.writeString(output.resolve("topic-error.html"), view.topicError("Study time cannot be below the minutes already completed.", exam, Map.of("action","update","examId",Long.toString(exam),"topicId",Long.toString(topic),"name","Derivatives changed","confidence","4","minutes","29")));
        Files.writeString(output.resolve("window-error.html"), view.availabilityError("That time overlaps an existing slot on this date.", Map.of("action","saveWindow","date","2030-11-19","start","11:00","end","13:00","minutes","500")));
        Files.writeString(output.resolve("exam-error.html"), view.examError("Please choose a future date.",Map.of("name","My exam","examDate","2020-01-01")));
        Files.writeString(output.resolve("topic-add-error.html"), view.topicError("Enter a valid confidence.",exam,Map.of("examId",Long.toString(exam),"name","New topic","confidence","6","minutes","90")));
        System.out.println("Rendered six fixtures from the real AppView and SQLite repositories.");
    }
}
