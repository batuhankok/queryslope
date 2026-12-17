package me.batuhan.queryslope.examples.jdbc;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import me.batuhan.queryslope.reporter.ReportJson;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComparisonApplicationTest {

  @Test
  void shouldReportTheSameRegressionInEveryRun(@TempDir Path directory) throws Exception {
    OperationResult first = ComparisonApplication.compare(directory.resolve("first"));
    OperationResult second = ComparisonApplication.compare(directory.resolve("second"));

    assertThat(first.verdict()).isEqualTo(Verdict.REGRESSION);
    assertThat(first.message())
        .isEqualTo(second.message())
        .contains("Size 1000: the number of queries increased from 1 to 1001.");
    assertThat(baseline(directory.resolve("first")))
        .isEqualTo(baseline(directory.resolve("second")));
    assertThat(directory.resolve("first/after/comparison.json"))
        .hasSameTextualContentAs(directory.resolve("second/after/comparison.json"));
    assertThat(Files.readString(directory.resolve("first/after/report.html")))
        .contains("\"comparison\"");
  }

  private static String baseline(Path directory) throws Exception {
    return ReportJson.write(ReportJson.read(directory.resolve("after/report.json")).toBaseline());
  }
}
