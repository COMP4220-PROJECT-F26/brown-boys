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
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.*;

public class TopicCompletionPageTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private TopicRepository topics;
    private PlanRepository plans;
    private HttpServer server;
    private URI address;
    private long examId;
    private long topicId;

    @Before
    public void setUp() throws Exception {
        var database = temporary.newFile("topic-page.db").toPath();
        var clock = Clock.fixed(
                Instant.parse("2030-11-18T09:00:00Z"),
                ZoneOffset.UTC);
        var date = LocalDate.of(2030, 11, 18);

        var exams = new ExamRepository(database);
        topics = new TopicRepository(database);
        var availability = new AvailabilityRepository(database);
        plans = new PlanRepository(database);

        examId = exams.save(new Exam(
                "Calculus", date.plusDays(2), clock));

        topicId = topics.save(new Topic(
                examId, "Derivatives", 4, 90));

        var task = new StudyPlanner.Task(
                examId, topicId, "Calculus", "Derivatives",
                date.plusDays(2), 4, 90);

        plans.replace(new StudyPlanner.Plan(
                List.of(new StudyPlanner.Session(
                        task, date.atTime(10, 0), 35)),
                List.of(new StudyPlanner.Shortfall(task, 55))),
                clock.instant());

        long sessionId = plans.read().orElseThrow()
                .sessions().get(0).id();
        assertTrue(plans.markCompleted(sessionId));

        var view = new AppView(
                exams, topics, availability, plans, clock);

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/topics", new TopicPage(exams, topics, view));
        server.start();

        address = URI.create(
                "http://127.0.0.1:"
                + server.getAddress().getPort() + "/topics");
    }

    @After
    public void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HttpResponse<String> submit(int minutes) throws Exception {
        String body = "action=update"
                + "&examId=" + examId
                + "&topicId=" + topicId
                + "&name=Edited+derivatives"
                + "&confidence=4"
                + "&minutes=" + minutes;

        var request = HttpRequest.newBuilder(address)
                .header("Content-Type",
                        "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        try (var client = HttpClient.newHttpClient()) {
            return client.send(
                    request, HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    public void rejectedEstimateKeepsFieldsAndSavedData()
            throws Exception {

        var response = submit(34);

        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains(
                "Study time cannot be below the minutes already completed."));
        assertTrue(response.body().contains(
                "value=\"Edited derivatives\""));
        assertTrue(response.body().contains("value=\"34\""));
        assertTrue(response.body().contains("data-editing=\"true\""));

        var topic = topics.findByExam(examId).get(0);
        assertEquals("Derivatives", topic.name());
        assertEquals(90, topic.requiredMinutes());

        var plan = plans.read().orElseThrow();
        assertFalse(plan.stale());
        assertEquals(PlanRepository.Status.COMPLETED,
                plan.sessions().get(0).status());
        assertEquals(35, plan.sessions().get(0).session().minutes());
    }

    @Test
    public void estimateEqualToCompletedMinutesCanBeSaved()
            throws Exception {

        var response = submit(35);

        assertEquals(303, response.statusCode());
        assertEquals(
                "/?saved=topic#topics-exam-" + examId,
                response.headers().firstValue("Location").orElseThrow());

        assertEquals(35,
                topics.findByExam(examId).get(0).requiredMinutes());

        var plan = plans.read().orElseThrow();
        assertTrue(plan.stale());
        assertEquals(PlanRepository.Status.COMPLETED,
                plan.sessions().get(0).status());
    }
}
