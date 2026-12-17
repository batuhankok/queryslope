package me.batuhan.queryslope.reporter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.reporter.TestReport.Counts;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import me.batuhan.queryslope.reporter.TestReport.Sample;

/** Wording that all text formats share. */
final class ReportSummary {

  private ReportSummary() {}

  static String counts(QueryReport report) {
    long violations = report.tests().stream().filter(ReportSummary::isViolation).count();
    long failed = count(report, Outcome.FAILED);
    long aborted = count(report, Outcome.ABORTED);
    List<String> parts = new ArrayList<>();
    parts.add(plural(report.tests().size(), "test", "tests") + " measured.");
    parts.add(plural(violations, "test", "tests") + " violated query limits.");
    if (failed > 0) {
      parts.add(plural(failed, "test", "tests") + " failed for other reasons.");
    }
    if (aborted > 0) {
      parts.add(plural(aborted, "test was", "tests were") + " aborted.");
    }
    return String.join(" ", parts);
  }

  /**
   * Failed tests are listed separately, because their violations may be a consequence of the
   * failure.
   */
  static boolean isViolation(TestReport test) {
    return test.outcome() == Outcome.PASSED && !test.violations().isEmpty();
  }

  static String result(TestReport test) {
    return switch (test.outcome()) {
      case FAILED -> "Test failed";
      case ABORTED -> "Aborted";
      case PASSED -> test.violations().isEmpty() ? "Passed" : "Limit violated";
    };
  }

  static String queries(TestReport test) {
    List<String> parts = new ArrayList<>();
    for (Sample sample : test.samples()) {
      String count = count(sample);
      parts.add(sample.size().isPresent() ? sample.size().getAsInt() + ": " + count : count);
    }
    return String.join(", ", parts);
  }

  /** Incomplete counts are lower bounds. */
  private static String count(Sample sample) {
    Optional<Counts> counts = sample.counts();
    if (sample.status() != Status.MEASURED || counts.isEmpty()) {
      return "not measured";
    }
    return (counts.get().complete() ? "" : "at least ") + counts.get().executions();
  }

  static String comparison(ReportComparison comparison) {
    return "Baseline comparison: "
        + switch (comparison.verdict()) {
          case PASS -> "no regressions.";
          case REGRESSION ->
              plural(
                      comparison.count(ReportComparison.Result.REGRESSED),
                      "regression",
                      "regressions")
                  + ".";
          case INCONCLUSIVE -> "inconclusive.";
          case ERROR -> "failed.";
        };
  }

  /**
   * Lists of new tests would hide the changes that need attention, so only their number is shown.
   */
  static Optional<String> addedTests(ReportComparison comparison) {
    long added = comparison.count(ReportComparison.Result.ADDED);
    return added == 0
        ? Optional.empty()
        : Optional.of(plural(added, "test is", "tests are") + " not part of the baseline.");
  }

  static boolean needsAttention(ReportComparison.TestComparison test) {
    return test.result() != ReportComparison.Result.UNCHANGED
        && test.result() != ReportComparison.Result.ADDED;
  }

  private static long count(QueryReport report, Outcome outcome) {
    return report.tests().stream().filter(test -> test.outcome() == outcome).count();
  }

  private static String plural(long count, String singular, String plural) {
    return count + " " + (count == 1 ? singular : plural);
  }
}
