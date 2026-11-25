package com.studyplanner;

import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import static org.junit.Assert.*;

public class GuidedFlowTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-11-18T09:00:00Z"), ZoneOffset.UTC);
    private AvailabilityRepository availability;
    private PlanRepository plans;
    private PlanningService service;
    private AppView view;
    private HttpServer server;
    private URI address;

    @Before public void setUp() throws Exception {
        var path = folder.newFile("guided.db").toPath();
        var exams = new ExamRepository(path);
        var topics = new TopicRepository(path);
        availability = new AvailabilityRepository(path);
        plans = new PlanRepository(path);
        long exam = exams.save(new Exam("Calculus <script>", DATE.plusDays(2), CLOCK));
        topics.save(new Topic(exam, "Derivatives", 2, 90));
        service = new PlanningService(exams, topics, availability, plans, CLOCK);
        view = new AppView(exams, topics, availability, plans, CLOCK);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/availability", new AvailabilityPage(availability, view));
        server.start();
        address = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/availability");
    }
    @After public void stop() { if (server != null) server.stop(0); }
    private HttpResponse<String> post(String body) throws Exception {
        var request = HttpRequest.newBuilder(address).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
    @Test public void oneFormCanSaveUsableTimeAndGenerateRealPlan() throws Exception {
        var response = post("action=saveWindow&date=2030-11-18&start=10%3A00&end=12%3A00&minutes=90");
        assertEquals(303, response.statusCode());
        assertTrue(response.headers().firstValue("Location").orElseThrow().contains("#availability-2030-11-18"));
        var plan = service.generate();
        assertEquals(90, plan.sessions().stream().mapToInt(s -> s.session().minutes()).sum());
        assertTrue(plan.shortfalls().isEmpty());
    }
    @Test public void overlapErrorReturnsToTimeStepAndPreservesEnteredFields() throws Exception {
        availability.saveWindow(new AvailabilitySlot(DATE, LocalTime.of(10, 0), LocalTime.of(12, 0)), 60);
        var response = post("action=saveWindow&date=2030-11-18&start=11%3A00&end=13%3A00&minutes=150");
        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("data-initial-step=\"3\""));
        assertTrue(response.body().contains("value=\"11:00\""));
        assertTrue(response.body().contains("value=\"150\""));
        assertTrue(response.body().contains("overlaps an existing slot"));
        assertEquals(60, availability.findLimits().get(0).minutes());
        assertEquals(1, availability.findSlots(DATE).size());
    }
    @Test public void exhaustedAllowanceExplainsWhyMoreFreeHoursDoNotHelp() throws Exception {
        availability.saveWindow(new AvailabilitySlot(DATE, LocalTime.of(10, 0), LocalTime.of(12, 0)), 30);
        var generated = service.generate();
        service.complete(generated.sessions().get(0).id());
        String page = view.examError("");
        assertTrue(page.contains("Already completed"));
        assertTrue(page.contains("Limit left after completed work"));
        assertTrue(page.contains("Daily limit reached."));
        assertTrue(page.contains("Extra free hours alone won’t increase this allowance."));
        assertTrue(page.contains("<dd>30 min</dd>"));
        assertTrue(page.contains("<dd>0 min</dd>"));
    }
    @Test public void wrongTimeOrderLeavesNoHalfSavedDay() throws Exception {
        var response = post("action=saveWindow&date=2030-11-18&start=12%3A00&end=10%3A00&minutes=90");
        assertEquals(400, response.statusCode());
        assertTrue(availability.findLimits().isEmpty());
        assertTrue(availability.findSlots(DATE).isEmpty());
    }
    @Test public void errorViewSelectsCorrectStepAndEscapesExamNames() throws Exception {
        String page = view.planError("Please check your study hours.");
        assertTrue(page.contains("data-initial-step=\"4\""));
        assertTrue(page.contains("Calculus &lt;script&gt;"));
        assertFalse(page.contains("Calculus <script>"));
        for (int step = 1; step <= 4; step++) assertTrue(page.contains("data-step=\"" + step + "\""));
        assertFalse(page.contains("<!--INITIAL_STEP-->"));
    }
    @Test public void missingExamEditStillShowsItsError() throws Exception {
        String page = view.examError("That exam no longer exists.",
                java.util.Map.of("id", "99999", "name", "Missing exam", "examDate", "2030-11-20"));
        assertTrue(page.contains("That exam no longer exists."));
        assertTrue(page.contains("data-initial-step=\"1\""));
    }
    @Test public void removeWindowPreservesCompletedHistoryAndMarksPlanOutdated() throws Exception {
        long id = availability.saveWindow(new AvailabilitySlot(DATE, LocalTime.of(10, 0), LocalTime.of(12, 0)), 30);
        service.complete(service.generate().sessions().get(0).id());
        var response = post("action=deleteSlot&date=2030-11-18&slotId=" + id);
        assertEquals(303, response.statusCode());
        assertTrue(availability.findSlots(DATE).isEmpty());
        var saved = plans.read().orElseThrow();
        assertTrue(saved.stale());
        assertEquals(PlanRepository.Status.COMPLETED, saved.sessions().get(0).status());
        assertTrue(view.examError("").contains("Completed history"));
    }
}
