package com.studyplanner;

import java.nio.file.*;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Local allowlisted symbolic checks; never execute uploaded code or shell commands. */
public class MathVerifier {
  public record Result(String result, String expected, String actual, String scope) {}

  private final Path python, script;

  public MathVerifier() {
    this(
        System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")
            ? Path.of(".math-env", "Scripts", "python.exe")
            : Path.of(".math-env", "bin", "python3"),
        Path.of("scripts", "check_math.py"));
  }

  MathVerifier(Path python, Path script) {
    this.python = python;
    this.script = script;
  }

  boolean installed() {
    return Files.isExecutable(python) && Files.isRegularFile(script);
  }

  public Result check(String expected, String actual) {
    if (expected.isBlank() || actual.isBlank())
      return new Result("unsupported", "", "", "No supported polynomial comparison was supplied.");
    if (!installed())
      return new Result(
          "unavailable",
          "",
          "",
          "Local math checks are not installed. See the optional math-check setup in README.md.");
    Process process = null;
    try {
      process =
          new ProcessBuilder(python.toAbsolutePath().toString(), script.toAbsolutePath().toString())
              .redirectError(ProcessBuilder.Redirect.DISCARD)
              .start();
      try (var out = process.getOutputStream()) {
        out.write(
            AssignmentReview.JSON.writeValueAsBytes(
                Map.of("expected", expected, "actual", actual)));
      }
      if (!process.waitFor(4, TimeUnit.SECONDS)) {
        process.destroyForcibly();
        return new Result("unsupported", "", "", "The math check exceeded its time limit.");
      }
      var root = AssignmentReview.JSON.readTree(process.getInputStream().readNBytes(8193));
      String result = root.path("result").asText();
      if (!java.util.Set.of("match", "mismatch", "unsupported", "unavailable").contains(result))
        throw new IllegalArgumentException();
      return new Result(
          result,
          root.path("expected").asText(),
          root.path("actual").asText(),
          root.path("scope").asText());
    } catch (InterruptedException e) {
      if (process != null) process.destroyForcibly();
      Thread.currentThread().interrupt();
      return new Result("unavailable", "", "", "Math check interrupted.");
    } catch (Exception e) {
      return new Result("unavailable", "", "", "The local math checker could not finish.");
    }
  }
}
