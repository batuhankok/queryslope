package me.batuhan.queryslope.reporter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Writes a report in all formats.
 *
 * @since 1.0.0
 */
public final class ReportWriter {

  private ReportWriter() {}

  /**
   * Writes {@code report.json}, {@code report.html}, {@code summary.md}, {@code junit.xml} and
   * {@code queries.csv}. With a comparison, the page, the summary and {@code junit.xml} include it,
   * and {@code comparison.json} is written as well. Without one, an existing {@code
   * comparison.json} is removed.
   *
   * @param directory the target directory, which is created if necessary
   */
  public static void write(
      QueryReport report, Optional<ReportComparison> comparison, Path directory)
      throws IOException {
    Files.createDirectories(directory);
    replace(directory.resolve("report.json"), ReportJson.write(report));
    replace(directory.resolve("report.html"), HtmlReport.render(report, comparison));
    replace(directory.resolve("summary.md"), MarkdownReport.render(report, comparison));
    replace(directory.resolve("junit.xml"), JunitXmlReport.render(report, comparison));
    replace(directory.resolve("queries.csv"), CsvReport.render(report));
    Path comparisonFile = directory.resolve("comparison.json");
    if (comparison.isPresent()) {
      replace(comparisonFile, Json.write(comparison.get().toMap()));
    } else {
      Files.deleteIfExists(comparisonFile);
    }
  }

  /** Renders a short text for the console, listing violations and changes. */
  public static String console(QueryReport report, Optional<ReportComparison> comparison) {
    return TextReport.render(report, comparison);
  }

  /** Replaces a file in one step, so that readers never see a partial file. */
  static void replace(Path file, String content) throws IOException {
    Path temporary = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
    try {
      Files.write(temporary, content.getBytes(StandardCharsets.UTF_8));
      try {
        Files.move(
            temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(temporary);
    }
  }
}
