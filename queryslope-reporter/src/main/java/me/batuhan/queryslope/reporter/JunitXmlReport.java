package me.batuhan.queryslope.reporter;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportComparison.Result;
import me.batuhan.queryslope.reporter.ReportComparison.TestComparison;
import me.batuhan.queryslope.reporter.TestReport.Outcome;

/**
 * Renders the analysis in the XML format that CI servers read for JUnit results.
 *
 * <p>Violated limits are failures. Tests that failed for other reasons are errors, because their
 * queries could not be analyzed. The message of the original failure is in the report of the build
 * tool. With a comparison, a second suite contains a failure for each regression and an error for
 * each test that could not be compared.
 */
final class JunitXmlReport {

  private JunitXmlReport() {}

  static String render(QueryReport report, Optional<ReportComparison> comparison) {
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
    out.append("  </testsuite>\n");
    comparison.ifPresent(value -> append(out, value));
    return out.append("</testsuites>\n").toString();
  }

  private static void append(StringBuilder out, ReportComparison comparison) {
    out.append("  <testsuite name=\"QuerySlope baseline\" tests=\"")
        .append(comparison.tests().size())
        .append("\" failures=\"")
        .append(comparison.count(Result.REGRESSED))
        .append("\" errors=\"")
        .append(comparison.count(Result.INCONCLUSIVE))
        .append("\" skipped=\"0\" time=\"0.000\">\n");
    for (TestComparison test : comparison.tests()) {
      int module = test.key().lastIndexOf(':', test.key().indexOf('#'));
      appendStart(
          out,
          module < 0 ? "" : test.key().substring(0, module),
          test.key().substring(module + 1),
          0);
      appendContent(out, content(test));
    }
    out.append("  </testsuite>\n");
  }

  private static String content(TestComparison test) {
    return switch (test.result()) {
      case REGRESSED -> problem("failure", "QueryRegression", test.reasons());
      case INCONCLUSIVE -> problem("error", "InconclusiveComparison", test.reasons());
      case UNCHANGED, IMPROVED, ADDED -> "";
    };
  }

  private static void append(StringBuilder out, TestReport test) {
    appendStart(out, test.module(), test.id(), micros(test));
    appendContent(out, content(test));
  }

  private static void appendStart(StringBuilder out, String module, String id, long micros) {
    int hash = id.indexOf('#');
    String className = hash < 0 ? id : id.substring(0, hash);
    out.append("    <testcase classname=\"")
        .append(escape(module.isEmpty() ? className : module + "." + className))
        .append("\" name=\"")
        .append(escape(id.substring(hash + 1)))
        .append("\" time=\"")
        .append(seconds(micros))
        .append('"');
  }

  private static void appendContent(StringBuilder out, String content) {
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
    return problem("failure", "QueryLimitViolation", test.violations());
  }

  private static String problem(String element, String type, List<String> messages) {
    String text = String.join("\n", messages);
    return "<%s message=\"%s\" type=\"%s\">%s</%s>"
        .formatted(element, escape(messages.get(0)), type, escape(text), element);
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
