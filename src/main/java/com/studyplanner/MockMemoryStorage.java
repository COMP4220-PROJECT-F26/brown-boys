package com.studyplanner;

import ca.uwindsor.studyplanner.mockexam.model.PlannerData;
import ca.uwindsor.studyplanner.mockexam.storage.LocalStorage;
import java.nio.file.Path;

/** Transaction-local adapter: MockExamService writes here, then SuiteStore commits to SQLite. */
final class MockMemoryStorage extends LocalStorage {
  private PlannerData data;

  MockMemoryStorage(PlannerData data) {
    super(Path.of("unused-memory-adapter"));
    this.data = data;
  }

  @Override
  public PlannerData load() {
    return data;
  }

  @Override
  public void save(PlannerData value) {
    data = value;
  }

  @Override
  public Path backup() {
    return Path.of("unused-memory-adapter");
  }
}
