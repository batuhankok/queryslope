package me.batuhan.queryslope.reporter;

import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportComparison.TestComparison;
import me.batuhan.queryslope.reporter.TestReport.Outcome;

/** Renders the console output. */
final class TextReport {

  private TextReport() {}

  static String render(QueryReport report, Optional<ReportComparison> comparison) {
    StringBuilder out = new StringBuilder(ReportSummary.counts(report)).append('\n');
    for (TestReport test : report.tests()) {
      if (test.outcome() == Outcome.FAILED) {
        out.append("\nTest failed: ").append(test.key()).append('\n');
      } else if (ReportSummary.isViolation(test)) {
        out.append("\nLimit violated: ").append(test.key()).append('\n');
        test.violations().forEach(violation -> append(out, violation));
      }
    }
    comparison.ifPresent(value -> append(out, value));
    return withoutControlCharacters(out.toString());
  }

  private static void append(StringBuilder out, ReportComparison comparison) {
    out.append('\n').append(ReportSummary.comparison(comparison)).append('\n');
    comparison.notes().forEach(note -> append(out, note));
    ReportSummary.addedTests(comparison).ifPresent(added -> append(out, added));
    for (TestComparison test : comparison.tests()) {
      if (ReportSummary.needsAttention(test)) {
        out.append('\n').append(test.result()).append(": ").append(test.key()).append('\n');
        test.reasons().forEach(reason -> append(out, reason));
        test.statements()
            .forEach(change ->
                append(out, change.before() + " to " + change.after() + " x " + change.label()));
        test.notes().forEach(note -> append(out, note));
      }
    }
  }

  private static void append(StringBuilder out, String text) {
    out.append("  ").append(text.replace("\n", "\n  ")).append('\n');
  }

  /** Prevents report content from moving the cursor or changing colors in a terminal. */
  static String withoutControlCharacters(String text) {
    return text.replaceAll("[\\p{Cntrl}\\p{Cf}&&[^\\n]]", "\uFFFD");
  }
}
