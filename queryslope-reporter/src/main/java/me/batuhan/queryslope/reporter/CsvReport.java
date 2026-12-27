package me.batuhan.queryslope.reporter;

import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import me.batuhan.queryslope.core.StatementCategory;
import me.batuhan.queryslope.reporter.TestReport.Counts;
import me.batuhan.queryslope.reporter.TestReport.Sample;

/** Renders one row per sample according to RFC 4180. */
final class CsvReport {

  private static final List<String> COLUMNS =
      List.of(
          "module",
          "test",
          "kind",
          "outcome",
          "violations",
          "growth",
          "size",
          "status",
          "queries",
          "statements",
          "selects",
          "inserts",
          "updates",
          "deletes",
          "failed",
          "complete",
          "elapsed_ms",
          "rows",
          "values");

  private CsvReport() {}

  static String render(QueryReport report) {
    StringBuilder out = new StringBuilder();
    appendRow(out, COLUMNS.stream());
    for (TestReport test : report.tests()) {
      for (Sample sample : test.samples()) {
        appendRow(out, Stream.concat(testColumns(test), sampleColumns(sample)));
      }
      if (test.samples().isEmpty()) {
        appendRow(out, Stream.concat(testColumns(test), Stream.generate(() -> "").limit(13)));
      }
    }
    return out.toString();
  }

  private static Stream<String> testColumns(TestReport test) {
    return Stream.of(
        test.module(),
        test.id(),
        test.kind().name(),
        test.outcome().name(),
        String.valueOf(test.violations().size()),
        test.growth().map(growth -> growth.type().name()).orElse(""));
  }

  private static Stream<String> sampleColumns(Sample sample) {
    Stream<String> labels =
        Stream.of(
            sample.size().isPresent() ? String.valueOf(sample.size().getAsInt()) : "",
            sample.status().name());
    return Stream.concat(
        labels,
        sample
            .counts()
            .map(CsvReport::countColumns)
            .orElseGet(() -> Stream.generate(() -> "").limit(11)));
  }

  private static Stream<String> countColumns(Counts counts) {
    return Stream.of(
        String.valueOf(counts.executions()),
        String.valueOf(counts.statements()),
        executions(counts, StatementCategory.SELECT),
        executions(counts, StatementCategory.INSERT),
        executions(counts, StatementCategory.UPDATE),
        executions(counts, StatementCategory.DELETE),
        String.valueOf(counts.failedExecutions()),
        String.valueOf(counts.complete()),
        milliseconds(counts.elapsedMicros()),
        optional(counts.rows()),
        optional(counts.values()));
  }

  private static String executions(Counts counts, StatementCategory category) {
    return String.valueOf(counts.executionsByCategory().getOrDefault(category, 0L));
  }

  private static String optional(OptionalLong count) {
    return count.isPresent() ? String.valueOf(count.getAsLong()) : "";
  }

  private static String milliseconds(OptionalLong micros) {
    return micros.isPresent()
        ? String.format(Locale.ROOT, "%.3f", micros.getAsLong() / 1_000.0)
        : "";
  }

  private static void appendRow(StringBuilder out, Stream<String> cells) {
    out.append(cells.map(CsvReport::escape).collect(Collectors.joining(","))).append("\r\n");
  }

  static String escape(String cell) {
    String value = cell;
    // Spreadsheets evaluate cells that start with these characters, even inside quotes.
    if (!cell.isEmpty() && "=+-@\t\r\n|%".indexOf(cell.charAt(0)) >= 0) {
      value = "'" + cell;
    }
    boolean quoted =
        value.chars().anyMatch(c -> c == ',' || c == '"' || c == '\n' || c == '\r' || c == ';');
    return quoted ? '"' + value.replace("\"", "\"\"") + '"' : value;
  }
}
