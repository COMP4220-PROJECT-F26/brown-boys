package com.studyplanner;

import com.sun.net.httpserver.*;
import java.net.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Isolated loopback server for browser/DOM integration checks; never opens the user's database. */
public final class UnifiedWebFixture {
  public static void main(String[] args) throws Exception {
    Clock clock = Clock.fixed(Instant.parse("2026-11-30T08:00:00Z"), ZoneOffset.UTC);
    Path[] database = {Files.createTempDirectory("study-planner-ui-").resolve("test.db")};
    SuiteStore[] store = {new SuiteStore(database[0], clock)};
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    for (String route :
        List.of("/suite", "/assets", "/home", "/grades", "/groups", "/mock-exams", "/rescue"))
      server.createContext(route, x -> new SuitePage(store[0]).handle(x));
    server.createContext(
        "/test/reset",
        x -> {
          try {
            database[0] = Files.createTempDirectory("study-planner-ui-").resolve("test.db");
            store[0] = new SuiteStore(database[0], clock);
            x.sendResponseHeaders(204, -1);
          } catch (Exception e) {
            throw new java.io.IOException(e);
          } finally {
            x.close();
          }
        });
    server.createContext(
        "/test/seed-rescue",
        x -> {
          try {
            var e = new ExamRepository(database[0]);
            var t = new TopicRepository(database[0]);
            var a = new AvailabilityRepository(database[0]);
            var p = new PlanRepository(database[0]);
            long exam = e.save(new Exam("Calculus", LocalDate.of(2026, 12, 4), clock));
            long topic = t.save(new Topic(exam, "Derivatives", 2, 180));
            a.saveWindow(
                new AvailabilitySlot(
                    LocalDate.of(2026, 11, 30), LocalTime.of(9, 0), LocalTime.of(12, 0)),
                180);
            var task =
                new StudyPlanner.Task(
                    exam, topic, "Calculus", "Derivatives", LocalDate.of(2026, 12, 4), 2, 180);
            p.replace(
                new StudyPlanner.Plan(
                    List.of(
                        new StudyPlanner.Session(task, LocalDateTime.of(2026, 11, 29, 9, 0), 60),
                        new StudyPlanner.Session(task, LocalDateTime.of(2026, 11, 30, 9, 0), 60)),
                    List.of(new StudyPlanner.Shortfall(task, 60))),
                clock.instant());
            x.sendResponseHeaders(204, -1);
          } catch (Exception e) {
            throw new java.io.IOException(e);
          } finally {
            x.close();
          }
        });
    Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
    server.start();
    System.out.println("UNIFIED_UI_READY http://127.0.0.1:" + server.getAddress().getPort());
  }
}
