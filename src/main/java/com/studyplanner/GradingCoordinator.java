package com.studyplanner;

import java.sql.SQLException;
import java.time.Clock;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** One grading request at a time; the app's HTTP thread remains free for normal use. */
public final class GradingCoordinator implements AutoCloseable {
  public interface Grader {
    boolean configured();

    String grade(MistakeStore.Assignment assignment) throws Exception;

    default String grade(
        MistakeStore.Assignment assignment, java.util.function.Consumer<String> progress)
        throws Exception {
      return grade(assignment);
    }

    default String grade(
        MistakeStore.Assignment assignment,
        java.util.function.Consumer<String> progress,
        boolean reread)
        throws Exception {
      return grade(assignment, progress);
    }
  }

  public static final class Failure extends Exception {
    final int retryAfter;

    public Failure(String message, int retryAfter) {
      super(message);
      this.retryAfter = retryAfter;
    }
  }

  private final MistakeStore store;
  private final Grader grader;
  private final Clock clock;
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(r -> {
        var t = new Thread(r, "assignment-feedback");
        t.setDaemon(true);
        return t;
      });
  private final AtomicBoolean busy = new AtomicBoolean();
  private final AtomicLong activeId = new AtomicLong();
  private final java.util.concurrent.atomic.AtomicReference<String> progress =
      new java.util.concurrent.atomic.AtomicReference<>("");

  public String progress(long id) {
    return activeId.get() == id ? progress.get() : "";
  }

  private final AtomicLong retryAt = new AtomicLong();
  private long serial;
  private Future<?> task;

  public GradingCoordinator(MistakeStore store, Grader grader, Clock clock) {
    this.store = store;
    this.grader = grader;
    this.clock = clock;
  }

  public boolean configured() {
    return grader.configured();
  }

  public void start(long id) throws SQLException {
    start(id, false);
  }

  public synchronized void start(long id, boolean reread) throws SQLException {
    if (!configured())
      throw new IllegalArgumentException(
          "Connect Gemini on this computer first. Run configure-gemini.command from the project"
              + " folder; never put the key in your browser or chat.");
    var a =
        store
            .find(id)
            .orElseThrow(() -> new IllegalArgumentException("That assignment no longer exists."));
    MistakeStore.validate(a.title(), a.instructions(), a.rubric(), a.answers(), a.maxMarks());
    if (a.answers().isBlank())
      throw new IllegalArgumentException("Add and save your answers before checking your work.");
    long seconds = (retryAt.get() - clock.millis() + 999) / 1000;
    if (seconds > 0)
      throw new IllegalArgumentException(
          "The AI provider’s free-tier cooldown is active. Try again in about "
              + seconds
              + " seconds.");
    if (!busy.compareAndSet(false, true))
      throw new IllegalArgumentException(
          "Another assignment is being checked. Wait for it to finish, then try again.");
    try {
      if (!store.claim(id))
        throw new IllegalArgumentException("This assignment is already being checked.");
      activeId.set(id);
      progress.set("Starting your assignment check…");
      long run = ++serial;
      task =
          worker.submit(() -> {
            try {
              String feedback =
                  grader.grade(
                      a,
                      message -> {
                        synchronized (this) {
                          if (serial == run) progress.set(message);
                        }
                      },
                      reread);
              AssignmentReview.parse(feedback, store.find(id).orElseThrow());
              synchronized (this) {
                if (serial == run) store.finish(id, feedback, "");
              }
            } catch (Exception e) {
              String message =
                  e instanceof Failure || e instanceof IllegalArgumentException
                      ? e.getMessage()
                      : "The AI check could not finish. Your answers are saved; try again later.";
              synchronized (this) {
                if (serial == run && e instanceof Failure f && f.retryAfter > 0)
                  retryAt.set(clock.millis() + f.retryAfter * 1000L);
              }
              try {
                synchronized (this) {
                  if (serial == run) store.finish(id, "", message);
                }
              } catch (SQLException failure) {
                System.err.println("Could not save assignment-check status.");
              }
              if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            } finally {
              synchronized (this) {
                if (serial == run) busy.set(false);
              }
            }
          });
    } catch (SQLException | RuntimeException e) {
      busy.set(false);
      if (e instanceof RejectedExecutionException)
        store.finish(
            id, "", "The server is stopping. Your draft is saved; try again after restarting.");
      throw e;
    }
  }

  public synchronized void cancel(long id) throws SQLException {
    if (!busy.get() || activeId.get() != id)
      throw new IllegalArgumentException(
          "That check is no longer running. Refresh to see its result.");
    serial++;
    if (task != null) task.cancel(true);
    busy.set(false);
    activeId.set(0);
    progress.set("");
    store.finish(
        id,
        "",
        "Check cancelled. Your answers and any completed independent question review are saved.");
  }

  @Override
  public void close() {
    worker.shutdownNow();
  }
}
