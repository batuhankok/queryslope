package me.batuhan.queryslope.reporter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportOperationsTest {

  @TempDir private Path directory;
  private Path before;
  private Path after;
  private Path baseline;
  private final ReportOperations operations = new ReportOperations(Map.of());

  @BeforeEach
  void writeReports() throws IOException {
    before = directory.resolve("before.json");
    after = directory.resolve("after.json");
    baseline = directory.resolve(".queryslope/baseline.json");
    write(before, Reports.of(Reports.joined()));
    write(after, Reports.of(Reports.lazy()));
  }

  private static void write(Path file, QueryReport report) throws IOException {
    Files.writeString(file, ReportJson.write(report));
  }

  @Test
  void shouldRecordAndCompare() throws IOException {
    assertThat(operations.record(before, baseline, false).verdict()).isEqualTo(Verdict.PASS);
    assertThat(operations.compare(baseline, before, Optional.empty()).verdict())
        .isEqualTo(Verdict.PASS);

    Path output = directory.resolve("comparison");
    OperationResult result = operations.compare(baseline, after, Optional.of(output));

    assertThat(result.verdict().exitCode()).isEqualTo(1);
    assertThat(result.message())
        .contains("Baseline comparison: 1 regression.")
        .contains("Size 100: the number of queries increased from 1 to 101.")
        .contains("0 to 100 x " + Reports.CUSTOMER_QUERY);
    assertThat(output)
        .isDirectoryContaining("glob:**comparison.json")
        .isDirectoryContaining("glob:**report.html");
    assertThat(Files.readString(output.resolve("summary.md"))).contains("## Changes");
  }

  @Test
  void shouldRecordTheSameBaselineForEqualCounts() throws IOException {
    operations.record(before, baseline, false);
    String first = Files.readString(baseline);
    write(before, QueryReport.merge(List.of(Reports.of(Reports.joined())), Instant.now()));
    operations.record(before, baseline, true);

    assertThat(Files.readString(baseline)).isEqualTo(first).doesNotContain("Micros", "generatedAt");
  }

  @Test
  void shouldOnlyReplaceABaselineOnRequest() throws IOException {
    operations.record(before, baseline, false);
    String original = Files.readString(baseline);

    OperationResult refused = operations.record(after, baseline, false);
    assertThat(refused.verdict()).isEqualTo(Verdict.ERROR);
    assertThat(refused.message()).contains("already exists");
    assertThat(Files.readString(baseline)).isEqualTo(original);

    operations.compare(baseline, after, Optional.empty());
    operations.check(after, Optional.of(baseline), Optional.empty());
    assertThat(Files.readString(baseline)).isEqualTo(original);

    assertThat(operations.record(after, baseline, true).message())
        .startsWith("Replaced ")
        .contains("Tests with violated limits: 1.");
    assertThat(Files.readString(baseline)).isNotEqualTo(original);
  }

  @Test
  void shouldNotRecordOnACiServer() {
    for (String variable : new String[] {"CI", "JENKINS_URL", "TF_BUILD", "TEAMCITY_VERSION"}) {
      OperationResult result =
          new ReportOperations(Map.of(variable, "true")).record(before, baseline, true);

      assertThat(result.verdict()).isEqualTo(Verdict.ERROR);
      assertThat(result.message()).contains("cannot be recorded on a CI server");
      assertThat(baseline).doesNotExist();
    }
    assertThat(
            new ReportOperations(Map.of("CI", "false")).record(before, baseline, false).verdict())
        .isEqualTo(Verdict.PASS);
  }

  @Test
  void shouldNotRecordUnusableReports() throws IOException {
    write(after, Reports.complete());
    OperationResult result = operations.record(after, baseline, false);

    assertThat(result.verdict()).isEqualTo(Verdict.ERROR);
    assertThat(result.message())
        .contains("InvoiceTest#shouldFail() failed.")
        .contains("InvoiceTest#shouldBeSkipped() was aborted.")
        .contains("InvoiceTest#shouldCallARemoteService() has an incomplete measurement.");
    write(after, Reports.of());
    assertThat(operations.record(after, baseline, false).message()).contains("contains no tests");
    assertThat(baseline).doesNotExist();
  }

  @Test
  void shouldDistinguishTheResultsOfACheck() throws IOException {
    assertThat(operations.check(before, Optional.empty(), Optional.empty()).verdict())
        .isEqualTo(Verdict.PASS);
    assertThat(operations.check(after, Optional.empty(), Optional.empty()).verdict())
        .isEqualTo(Verdict.REGRESSION);
    assertThat(operations.check(before, Optional.of(after), Optional.empty()).verdict())
        .isEqualTo(Verdict.PASS);

    write(after, Reports.of(Reports.limited("ATest#fails()", Outcome.FAILED, 0, true)));
    assertThat(operations.check(after, Optional.empty(), Optional.empty()).verdict())
        .isEqualTo(Verdict.INCONCLUSIVE);
    write(after, Reports.of());
    assertThat(operations.check(after, Optional.empty(), Optional.empty()).verdict())
        .isEqualTo(Verdict.INCONCLUSIVE);
  }

  @Test
  void shouldReportMissingAndInvalidFilesAsErrors() throws IOException {
    Files.writeString(after, "{\"password\": \"hunter2\"}");

    OperationResult missing = operations.check(before, Optional.of(baseline), Optional.empty());
    OperationResult invalid = operations.compare(after, before, Optional.empty());

    assertThat(missing.verdict().exitCode()).isEqualTo(2);
    assertThat(missing.message()).contains("baseline.json does not exist.");
    assertThat(invalid.verdict()).isEqualTo(Verdict.ERROR);
    assertThat(invalid.message()).contains("Failed to load").doesNotContain("hunter2");
  }

  @Test
  void shouldTellThatACheckHadNoBaseline() {
    assertThat(operations.check(before, Optional.empty(), Optional.empty()).message())
        .endsWith("There is no baseline, so only the limits were checked.");
    assertThat(operations.check(before, Optional.of(after), Optional.empty()).message())
        .doesNotContain("no baseline");
  }

  @Test
  void shouldAddTheComparisonToTheReportOfACheck() throws IOException {
    operations.record(before, baseline, false);
    Path output = directory.resolve("output");

    operations.check(after, Optional.of(baseline), Optional.of(output));

    assertThat(output.resolve("comparison.json")).content().contains("REGRESSED");
    assertThat(output.resolve("summary.md")).content().contains("## Changes");
    assertThat(output.resolve("junit.xml")).content().contains("type=\"QueryRegression\"");
  }

  @Test
  void shouldCombineReports() throws IOException {
    Path billing = directory.resolve("billing.json");
    write(
        billing,
        Reports.of(
            Reports.limited("InvoiceTest#shouldStayWithinLimits()", Outcome.PASSED, 2, true)));
    Path output = directory.resolve("combined");

    OperationResult result = operations.report(List.of(before, billing), output);

    assertThat(result.verdict()).isEqualTo(Verdict.PASS);
    assertThat(ReportJson.read(output.resolve("report.json")).tests()).hasSize(2);
    assertThat(output.resolve("report.html")).exists();
  }

  @Test
  void shouldRejectReportsThatCannotBeCombined() {
    Path output = directory.resolve("combined");

    assertThat(operations.report(List.of(), output).verdict()).isEqualTo(Verdict.ERROR);
    OperationResult duplicates = operations.report(List.of(before, after), output);
    assertThat(duplicates.verdict()).isEqualTo(Verdict.ERROR);
    assertThat(duplicates.message()).contains("Set queryslope.module to tell modules apart.");
    assertThat(output).doesNotExist();
  }
}
