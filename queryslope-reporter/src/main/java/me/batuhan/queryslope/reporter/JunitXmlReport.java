package me.batuhan.queryslope.reporter;

import java.util.List;
import java.util.Locale;
import me.batuhan.queryslope.reporter.TestReport.Outcome;

/**
 * Renders the analysis in the XML format that CI servers read for JUnit results.
 *
 * <p>Violated limits are failures. Tests that failed for other reasons are errors, because their
 * queries could not be analyzed. The message of the original failure is in the report of the build
 * tool.
 */
final class JunitXmlReport {

  private JunitXmlReport() {}

  static String render(QueryReport report) {
    List<TestReport> tests = report.tests();
    StringBuilder out = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    out.append("<testsuites>\n  <testsuite name=\"QuerySlope\" tests=\"").append(tests.size());
    out.append("\" failures=\"").append(tests.stream().filter(ReportSummary::isViolation).count());
    out.append("\" errors=\"").append(count(tests, Outcome.FAILED));
    out.append("\" skipped=\"").append(count(tests, Outcome.ABORTED));
    out.append("\" time=\"")
        .append(seconds(tests.stream().mapToLong(JunitXmlReport::micros).sum()));
    out.append("\">\n");
    tests.forEach(test -> append(out, test));
    return out.append("  </testsuite>\n</testsuites>\n").toString();
  }

  private static void append(StringBuilder out, TestReport test) {
    int hash = test.id().indexOf('#');
    String className = hash < 0 ? test.id() : test.id().substring(0, hash);
    out.append("    <testcase classname=\"")
        .append(escape(test.module().isEmpty() ? className : test.module() + "." + className))
        .append("\" name=\"")
        .append(escape(test.id().substring(hash + 1)))
        .append("\" time=\"")
        .append(seconds(micros(test)))
        .append('"');
    String content = content(test);
    if (content.isEmpty()) {
      out.append("/>\n");
    } else {
      out.append(">\n      ").append(content).append("\n    </testcase>\n");
    }
  }

  private static String content(TestReport test) {
    if (test.outcome() == Outcome.ABORTED) {
      return "<skipped message=\"The test was aborted.\"/>";
    }
    if (test.outcome() == Outcome.FAILED) {
      return "<error message=\"The test failed, so its queries were not analyzed.\" type=\""
          + escape(test.failureType().orElse("unknown"))
          + "\"/>";
    }
    if (test.violations().isEmpty()) {
      return "";
    }
    return "<failure message=\""
        + escape(test.violations().get(0))
        + "\" type=\"QueryLimitViolation\">"
        + escape(String.join("\n", test.violations()))
        + "</failure>";
  }

  private static long count(List<TestReport> tests, Outcome outcome) {
    return tests.stream().filter(test -> test.outcome() == outcome).count();
  }

  private static long micros(TestReport test) {
    return test.samples().stream()
        .flatMap(sample -> sample.counts().stream())
        .mapToLong(counts -> counts.elapsedMicros().orElse(0))
        .sum();
  }

  private static String seconds(long micros) {
    return String.format(Locale.ROOT, "%.3f", micros / 1_000_000.0);
  }

  static String escape(String text) {
    StringBuilder out = new StringBuilder();
    text.codePoints()
        .forEach(c -> {
          switch (c) {
            case '&' -> out.append("&amp;");
            case '<' -> out.append("&lt;");
            case '>' -> out.append("&gt;");
            case '"' -> out.append("&quot;");
            case '\n' -> out.append("&#10;");
            case '\t' -> out.append("&#9;");
            default -> out.appendCodePoint(isXmlCharacter(c) ? c : 0xFFFD);
          }
        });
    return out.toString();
  }

  /** XML 1.0 cannot represent most control characters, not even as a reference. */
  private static boolean isXmlCharacter(int c) {
    return (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD) || c >= 0x10000;
  }
}
