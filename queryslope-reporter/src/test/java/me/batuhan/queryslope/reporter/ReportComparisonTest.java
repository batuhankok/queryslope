package me.batuhan.queryslope.reporter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeMap;
import me.batuhan.queryslope.analysis.Growth;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.reporter.ReportComparison.Change;
import me.batuhan.queryslope.reporter.ReportComparison.Result;
import me.batuhan.queryslope.reporter.ReportComparison.TestComparison;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import me.batuhan.queryslope.reporter.TestReport.Sample;
import org.junit.jupiter.api.Test;

class ReportComparisonTest {

  private static final String INVOICES = "com.example.billing.InvoiceTest#shouldListInvoices()";

  private static ReportComparison compare(TestReport before, TestReport after) {
    return ReportComparison.compare(Reports.of(before).toBaseline(), Reports.of(after));
  }

  private static TestReport withSamples(Sample... samples) {
    return Reports.scaling(Reports.ORDERS, Growth.CONSTANT, List.of(samples), List.of());
  }

  @Test
  void shouldReportMoreQueriesAsRegression() {
    ReportComparison comparison = compare(Reports.joined(), Reports.lazy());

    assertThat(comparison.verdict()).isEqualTo(Verdict.REGRESSION);
    TestComparison test = comparison.tests().get(0);
    assertThat(test.result()).isEqualTo(Result.REGRESSED);
    assertThat(test.reasons())
        .containsExactly(
            "Size 1: the number of queries increased from 1 to 2.",
            "Size 10: the number of queries increased from 1 to 11.",
            "Size 100: the number of queries increased from 1 to 101.",
            "The number of N+1 queries increased from 0 to 1.");
    assertThat(test.statements())
        .containsExactly(
            new Change(Reports.CUSTOMER_QUERY, 0, 100),
            new Change("select reference, customer_id from orders", 0, 1),
            new Change(Reports.JOIN_QUERY, 1, 0));
  }

  @Test
  void shouldReportFewerQueriesAsImprovement() {
    ReportComparison comparison = compare(Reports.lazy(), Reports.joined());

    assertThat(comparison.verdict()).isEqualTo(Verdict.PASS);
    assertThat(comparison.tests().get(0).result()).isEqualTo(Result.IMPROVED);
  }

  @Test
  void shouldAcceptEqualCounts() {
    ReportComparison comparison = compare(Reports.lazy(), Reports.lazy());

    assertThat(comparison.verdict()).isEqualTo(Verdict.PASS);
    assertThat(comparison.tests().get(0).result()).isEqualTo(Result.UNCHANGED);
    assertThat(comparison.notes()).isEmpty();
  }

  @Test
  void shouldNotIgnoreMissingTestsAndSizes() {
    ReportComparison missingTest =
        ReportComparison.compare(Reports.of(Reports.joined()), Reports.of());
    ReportComparison missingSize =
        compare(
            withSamples(Reports.sample(1, 1), Reports.sample(10, 1)),
            withSamples(Reports.sample(1, 1), Reports.sample(20, 1)));

    assertThat(missingTest.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(missingTest.tests().get(0).reasons())
        .containsExactly("The test is missing in the current report.");
    assertThat(missingSize.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(missingSize.tests().get(0).reasons())
        .containsExactly("Size 10 is missing in the current report.");
    assertThat(missingSize.tests().get(0).notes())
        .containsExactly("Size 20 is not part of the baseline.");
  }

  @Test
  void shouldPreferRegressionsOverMissingSizes() {
    assertThat(
            compare(
                    withSamples(Reports.sample(1, 1), Reports.sample(10, 1)),
                    withSamples(Reports.sample(1, 2)))
                .verdict())
        .isEqualTo(Verdict.REGRESSION);
  }

  @Test
  void shouldNotCompareFailedOrIncompleteMeasurements() {
    Sample failed = new Sample(OptionalInt.of(10), Status.FAILED, Optional.empty());

    assertThat(
            compare(
                    withSamples(Reports.sample(1, 1), Reports.sample(10, 1)),
                    withSamples(Reports.sample(1, 1), failed))
                .tests()
                .get(0)
                .reasons())
        .containsExactly("The test failed.", "Size 10 has no complete measurement.");
    assertThat(
            compare(
                    Reports.limited(INVOICES, Outcome.PASSED, 2, true),
                    Reports.limited(INVOICES, Outcome.PASSED, 1, false))
                .verdict())
        .isEqualTo(Verdict.INCONCLUSIVE);
  }

  @Test
  void shouldNotCompareDifferentDatabases() {
    TestReport postgres = Reports.joined();
    TestReport h2 =
        new TestReport(
            postgres.module(),
            postgres.id(),
            postgres.kind(),
            postgres.outcome(),
            postgres.failureType(),
            List.of("H2"),
            postgres.limits(),
            postgres.policy(),
            postgres.violations(),
            postgres.growth(),
            postgres.samples(),
            postgres.statements());

    assertThat(compare(postgres, h2).tests().get(0).reasons())
        .containsExactly("The database changed from PostgreSQL to H2.");
    assertThat(compare(postgres, h2).verdict()).isEqualTo(Verdict.INCONCLUSIVE);
  }

  @Test
  void shouldDetectTheFirstQueryOfATest() {
    TestReport recorded = Reports.limited(INVOICES, Outcome.PASSED, 2, true);
    TestReport withoutQueries =
        new TestReport(
            recorded.module(),
            recorded.id(),
            recorded.kind(),
            recorded.outcome(),
            recorded.failureType(),
            List.of(),
            recorded.limits(),
            recorded.policy(),
            recorded.violations(),
            recorded.growth(),
            Reports.limited(INVOICES, Outcome.PASSED, 0, true).samples(),
            recorded.statements());

    assertThat(compare(withoutQueries, recorded).verdict()).isEqualTo(Verdict.REGRESSION);
    assertThat(compare(recorded, withoutQueries).tests().get(0).result())
        .isEqualTo(Result.IMPROVED);
  }

  @Test
  void shouldMentionChangedVersionsAndNewTests() {
    QueryReport upgraded =
        new QueryReport(
            Reports.of().generatedAt(),
            new TreeMap<>(Map.of("java", List.of("21.0.1"))),
            List.of(Reports.joined(), Reports.limited(INVOICES, Outcome.PASSED, 2, true)));

    ReportComparison comparison = ReportComparison.compare(Reports.of(Reports.joined()), upgraded);

    assertThat(comparison.verdict()).isEqualTo(Verdict.PASS);
    assertThat(comparison.notes())
        .containsExactly(
            "The version of hibernate changed from 6.6.53.Final to none.",
            "The version of java changed from 17.0.12 to 21.0.1.");
    assertThat(comparison.count(Result.ADDED)).isEqualTo(1);
  }

  @Test
  void shouldNotAcceptAnEmptyBaseline() {
    assertThat(ReportComparison.compare(Reports.of(), Reports.of(Reports.lazy())).verdict())
        .isEqualTo(Verdict.INCONCLUSIVE);
  }
}
