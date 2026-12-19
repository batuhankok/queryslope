package me.batuhan.queryslope.reporter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.reporter.TestReport.Counts;
import me.batuhan.queryslope.reporter.TestReport.Outcome;

/**
 * The operations that build tools and the command line offer. Problems are returned as {@link
 * Verdict#ERROR} and never thrown.
 *
 * @since 1.0.0
 */
public final class ReportOperations {

  /** The location of the baseline in a project. */
  public static final Path DEFAULT_BASELINE = Path.of(".queryslope", "baseline.json");

  private static final List<String> CI_VARIABLES =
      List.of("CI", "JENKINS_URL", "TF_BUILD", "TEAMCITY_VERSION");

  private static final String WITHOUT_BASELINE =
      "\n\nThere is no baseline, so only the limits were checked.";

  private final Map<String, String> environment;

  /** Uses the environment variables of this process to detect CI servers. */
  public ReportOperations() {
    this(System.getenv());
  }

  /** Uses the given environment variables to detect CI servers. */
  public ReportOperations(Map<String, String> environment) {
    this.environment = Map.copyOf(environment);
  }

  /**
   * The outcome of an operation.
   *
   * @param verdict the result
   * @param message text for the console
   */
  public record OperationResult(Verdict verdict, String message) {}

  private interface Operation {
    OperationResult run() throws IOException;
  }

  /**
   * Writes a report in all formats, and combines the reports of several modules.
   *
   * <p>The verdict tells only whether the report was written. Use {@link #check} to evaluate it.
   *
   * @param reports the {@code report.json} files to combine, at least one
   * @param output the directory for the report
   */
  public OperationResult report(List<Path> reports, Path output) {
    return run(() -> {
      if (reports.isEmpty()) {
        return error("There is no report to write. Run the tests first.");
      }
      List<QueryReport> loaded = new ArrayList<>();
      for (Path file : reports) {
        loaded.add(read(file));
      }
      QueryReport report;
      try {
        report = loaded.size() == 1 ? loaded.get(0) : QueryReport.merge(loaded, Instant.now());
      } catch (IllegalArgumentException e) {
        return error("The reports cannot be combined. " + e.getMessage());
      }
      ReportWriter.write(report, Optional.empty(), output);
      return new OperationResult(
          Verdict.PASS,
          ReportWriter.console(report, Optional.empty()).stripTrailing()
              + "\n\nReport: "
              + output.resolve("report.html").toAbsolutePath());
    });
  }

  /**
   * Writes a baseline from a report. This is the only operation that changes a baseline. It refuses
   * to
   *
   * <ul>
   *   <li>run on a CI server, where nobody reviews the change
   *   <li>use a report without tests, or with failed tests or incomplete measurements
   *   <li>overwrite a baseline unless {@code replace} is set
   * </ul>
   *
   * <p>Tests with violated limits are accepted, so that a project can record its current state. The
   * message contains their number.
   *
   * @param report the report to accept
   * @param baseline the file to write
   * @param replace whether an existing baseline may be overwritten
   */
  public OperationResult record(Path report, Path baseline, boolean replace) {
    return run(() -> {
      if (isCiServer()) {
        return error(
            "The baseline cannot be recorded on a CI server. Record it locally and commit it.");
      }
      boolean exists = Files.exists(baseline);
      if (exists && !replace) {
        return error(
            "The baseline " + baseline + " already exists. Allow replacing it to update it.");
      }
      QueryReport accepted = read(report);
      List<String> problems = unusableTests(accepted);
      if (accepted.tests().isEmpty()) {
        problems.add("The report contains no tests.");
      }
      if (!problems.isEmpty()) {
        return error("The report cannot become a baseline.\n  " + String.join("\n  ", problems));
      }
      Path parent = baseline.toAbsolutePath().getParent();
      Files.createDirectories(parent);
      ReportWriter.replace(
          parent.resolve(baseline.getFileName()), ReportJson.write(accepted.toBaseline()));
      return new OperationResult(Verdict.PASS, recorded(baseline, exists, accepted));
    });
  }

  /**
   * Compares a report with a baseline.
   *
   * @param baseline a baseline or an earlier report
   * @param report the current report
   * @param output the directory that receives the report including the comparison, or empty to
   *     write nothing
   */
  public OperationResult compare(Path baseline, Path report, Optional<Path> output) {
    return run(() -> {
      QueryReport current = read(report);
      ReportComparison comparison = ReportComparison.compare(read(baseline), current);
      if (output.isPresent()) {
        ReportWriter.write(current, Optional.of(comparison), output.get());
      }
      return new OperationResult(
          comparison.verdict(), ReportWriter.console(current, Optional.of(comparison)));
    });
  }

  /**
   * Decides whether a report is acceptable. Violated limits and regressions result in {@link
   * Verdict#REGRESSION}. Failed tests and incomplete measurements are inconclusive.
   *
   * @param report the current report
   * @param baseline the baseline, or empty to check the limits only. A missing file is an error
   * @param output the directory that receives the report including the comparison, or empty to
   *     write nothing
   */
  public OperationResult check(Path report, Optional<Path> baseline, Optional<Path> output) {
    return run(() -> {
      QueryReport current = read(report);
      Optional<ReportComparison> comparison =
          baseline.isPresent()
              ? Optional.of(ReportComparison.compare(read(baseline.get()), current))
              : Optional.empty();
      boolean violated = current.tests().stream().anyMatch(ReportSummary::isViolation);
      boolean inconclusive = current.tests().isEmpty() || !unusableTests(current).isEmpty();
      Verdict verdict = comparison.map(ReportComparison::verdict).orElse(Verdict.PASS);
      if (violated) {
        verdict = Verdict.REGRESSION;
      } else if (inconclusive && verdict == Verdict.PASS) {
        verdict = Verdict.INCONCLUSIVE;
      }
      if (output.isPresent()) {
        ReportWriter.write(current, comparison, output.get());
      }
      String message = ReportWriter.console(current, comparison);
      return new OperationResult(
          verdict, baseline.isPresent() ? message : message.stripTrailing() + WITHOUT_BASELINE);
    });
  }

  private static String recorded(Path baseline, boolean replaced, QueryReport report) {
    int tests = report.tests().size();
    long violations = report.tests().stream().filter(ReportSummary::isViolation).count();
    return (replaced ? "Replaced " : "Recorded ")
        + baseline
        + " with "
        + tests
        + (tests == 1 ? " test." : " tests.")
        + (violations == 0 ? "" : " Tests with violated limits: " + violations + ".")
        + " Review and commit the file.";
  }

  static QueryReport read(Path file) throws IOException {
    try {
      return ReportJson.read(file);
    } catch (NoSuchFileException e) {
      throw new IOException("The file " + file + " does not exist.", e);
    } catch (InvalidReportException e) {
      throw new IOException("Failed to load " + file + ". " + e.getMessage() + ".", e);
    }
  }

  private static List<String> unusableTests(QueryReport report) {
    List<String> problems = new ArrayList<>();
    for (TestReport test : report.tests()) {
      if (test.outcome() == Outcome.FAILED) {
        problems.add(test.key() + " failed.");
      } else if (test.outcome() == Outcome.ABORTED) {
        problems.add(test.key() + " was aborted.");
      } else if (!test.samples().stream()
          .allMatch(sample ->
              sample.status() == Status.MEASURED
                  && sample.counts().map(Counts::complete).orElse(false))) {
        problems.add(test.key() + " has an incomplete measurement.");
      }
    }
    return problems;
  }

  /** {@return whether the environment variables are those of a CI server} */
  public boolean isCiServer() {
    return CI_VARIABLES.stream()
        .map(name -> environment.getOrDefault(name, ""))
        .anyMatch(value -> !value.isBlank() && !value.equalsIgnoreCase("false"));
  }

  private static OperationResult run(Operation operation) {
    try {
      return operation.run();
    } catch (IOException e) {
      return error(describe(e));
    }
  }

  static String describe(IOException e) {
    return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
  }

  private static OperationResult error(String message) {
    return new OperationResult(Verdict.ERROR, TextReport.withoutControlCharacters(message));
  }
}
