package me.batuhan.queryslope.reporter;

import java.util.List;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportComparison.TestComparison;

/**
 * Renders a summary for pull requests and CI job pages.
 *
 * <p>All report content is placed in {@code code} or {@code pre} elements and escaped for HTML and
 * Markdown, so that it cannot add links, mentions or markup.
 */
final class MarkdownReport {

  private MarkdownReport() {}

  static String render(QueryReport report, Optional<ReportComparison> comparison) {
    StringBuilder out = new StringBuilder("# Query report\n\n");
    out.append(ReportSummary.counts(report)).append('\n');
    comparison.ifPresent(value -> append(out, value));
    if (!report.tests().isEmpty()) {
      out.append("\n## Tests\n\n| Test | Result | Growth | Queries |\n| --- | --- | --- | --- |\n");
      for (TestReport test : report.tests()) {
        appendRow(
            out,
            code(displayName(test)),
            ReportSummary.result(test),
            test.growth().map(growth -> growth.type().name()).orElse(""),
            ReportSummary.queries(test));
      }
    }
    List<TestReport> violations =
        report.tests().stream().filter(ReportSummary::isViolation).toList();
    if (!violations.isEmpty()) {
      out.append("\n## Violated limits\n");
      for (TestReport test : violations) {
        out.append('\n').append(code(test.key())).append("\n\n");
        appendBlock(out, test.violations());
      }
    }
    return out.toString();
  }

  private static void append(StringBuilder out, ReportComparison comparison) {
    out.append('\n').append(ReportSummary.comparison(comparison)).append('\n');
    ReportSummary.addedTests(comparison)
        .ifPresent(added -> out.append('\n').append(added).append('\n'));
    if (!comparison.notes().isEmpty()) {
      out.append('\n');
      appendBlock(out, comparison.notes());
    }
    List<TestComparison> changed =
        comparison.tests().stream().filter(ReportSummary::needsAttention).toList();
    if (changed.isEmpty()) {
      return;
    }
    out.append("\n## Changes\n\n| Test | Result | Details |\n| --- | --- | --- |\n");
    for (TestComparison test : changed) {
      appendRow(
          out,
          code(test.key()),
          test.result().name(),
          test.reasons().stream()
              .map(MarkdownReport::code)
              .reduce((a, b) -> a + "<br>" + b)
              .orElse(""));
    }
  }

  private static void appendRow(StringBuilder out, String... cells) {
    out.append("| ").append(String.join(" | ", cells)).append(" |\n");
  }

  private static void appendBlock(StringBuilder out, List<String> lines) {
    out.append("<pre>\n");
    lines.forEach(line -> out.append(escape(line).replace("&#10;", "\n")).append('\n'));
    out.append("</pre>\n");
  }

  private static String displayName(TestReport test) {
    return test.module().isEmpty() ? test.shortName() : test.module() + ": " + test.shortName();
  }

  private static String code(String text) {
    return "<code>" + escape(text) + "</code>";
  }

  /** Encodes everything except letters, digits and harmless punctuation. */
  static String escape(String text) {
    StringBuilder out = new StringBuilder();
    text.codePoints()
        .forEach(c -> {
          if (Character.isLetterOrDigit(c) || " .,()=?/'".indexOf(c) >= 0) {
            out.appendCodePoint(c);
          } else if (c == '\n') {
            out.append("&#10;");
          } else if (Character.isISOControl(c)
              || Character.getType(c) == Character.FORMAT
              || Character.getType(c) == Character.SURROGATE) {
            out.append('\uFFFD');
          } else {
            out.append("&#").append(c).append(';');
          }
        });
    return out.toString();
  }
}
