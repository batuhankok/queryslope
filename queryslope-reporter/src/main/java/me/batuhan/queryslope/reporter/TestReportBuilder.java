package me.batuhan.queryslope.reporter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import me.batuhan.queryslope.analysis.GrowthEstimate;
import me.batuhan.queryslope.analysis.QueryExpectations;
import me.batuhan.queryslope.analysis.ScalingAnalysis;
import me.batuhan.queryslope.analysis.ScalingPolicy;
import me.batuhan.queryslope.analysis.ScalingSample;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.analysis.ShapeGrowth;
import me.batuhan.queryslope.core.CallSite;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.ShapeStatistics;
import me.batuhan.queryslope.core.SqlShape;
import me.batuhan.queryslope.core.StatementCategory;
import me.batuhan.queryslope.reporter.TestReport.Counts;
import me.batuhan.queryslope.reporter.TestReport.Kind;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import me.batuhan.queryslope.reporter.TestReport.Policy;
import me.batuhan.queryslope.reporter.TestReport.Sample;
import me.batuhan.queryslope.reporter.TestReport.Statement;
import me.batuhan.queryslope.reporter.TestReport.TotalGrowth;

/**
 * Creates test reports from measurements.
 *
 * @since 1.0.0
 */
public final class TestReportBuilder {

  private final String module;
  private final String id;
  private Outcome outcome = Outcome.PASSED;
  private Optional<String> failureType = Optional.empty();
  private SortedMap<String, Integer> limits = new TreeMap<>();
  private final List<String> violations = new ArrayList<>();

  private TestReportBuilder(String module, String id) {
    this.module = module;
    this.id = id;
  }

  /**
   * Starts a report.
   *
   * @param module the module that contains the test, or an empty string
   * @param id identifies the test within the module across runs
   */
  public static TestReportBuilder forTest(String module, String id) {
    return new TestReportBuilder(module, id);
  }

  /** Marks the test as failed for a reason other than its queries. Only the type is recorded. */
  public TestReportBuilder failed(Throwable failure) {
    outcome = Outcome.FAILED;
    failureType = Optional.of(failure.getClass().getName());
    return this;
  }

  public TestReportBuilder aborted() {
    outcome = Outcome.ABORTED;
    return this;
  }

  /** Adds the limits that applied to the test. */
  public TestReportBuilder limits(QueryExpectations expectations) {
    limits = expectations.limits();
    return this;
  }

  /** Adds violated limits. They do not mark the test as failed. */
  public TestReportBuilder violated(List<String> violations) {
    this.violations.addAll(violations);
    return this;
  }

  /** Reports measurements of a test that is not a scaling test, in execution order. */
  public TestReport measured(List<Measurement> measurements) {
    List<Sample> samples =
        measurements.stream()
            .map(value ->
                new Sample(OptionalInt.empty(), Status.MEASURED, Optional.of(counts(value))))
            .toList();
    return new TestReport(
        module,
        id,
        limits.isEmpty() ? Kind.MEASUREMENT : Kind.LIMITS,
        outcome,
        failureType,
        databases(measurements),
        limits,
        Optional.empty(),
        violations,
        Optional.empty(),
        samples,
        statements(measurements.stream().map(Optional::of).toList(), Map.of()));
  }

  /**
   * Reports a scaling test. The test counts as failed if one of its samples failed, and as aborted
   * if all of them were aborted.
   */
  public TestReport scaling(ScalingAnalysis analysis, ScalingPolicy policy) {
    List<ScalingSample> scalingSamples = analysis.samples();
    violations.addAll(analysis.violations());
    if (scalingSamples.stream().anyMatch(sample -> sample.status() == Status.FAILED)) {
      outcome = Outcome.FAILED;
    } else if (scalingSamples.stream().allMatch(sample -> sample.status() == Status.ABORTED)) {
      outcome = Outcome.ABORTED;
    }
    List<Sample> samples =
        scalingSamples.stream()
            .map(sample ->
                new Sample(
                    OptionalInt.of(sample.size()),
                    sample.status(),
                    sample.measurement().map(TestReportBuilder::counts)))
            .toList();
    Map<SqlShape, ShapeGrowth> growth = new LinkedHashMap<>();
    analysis.shapes().forEach(shape -> growth.put(shape.shape(), shape));
    GrowthEstimate total = analysis.total();
    return new TestReport(
        module,
        id,
        Kind.SCALING,
        outcome,
        failureType,
        databases(
            scalingSamples.stream().flatMap(sample -> sample.measurement().stream()).toList()),
        limits,
        Optional.of(
            new Policy(
                policy.failOnNPlusOne(),
                policy.failOnInconclusive(),
                policy.maxQueryGrowthRatio(),
                policy.maxRowsPerRecord(),
                policy.maxValuesPerRecord())),
        outcome == Outcome.ABORTED ? List.of() : violations,
        Optional.of(new TotalGrowth(total.growth(), total.queriesPerRecord(), total.explanation())),
        samples,
        statements(scalingSamples.stream().map(ScalingSample::measurement).toList(), growth));
  }

  private static Counts counts(Measurement measurement) {
    SortedMap<StatementCategory, Long> byCategory = new TreeMap<>();
    for (StatementCategory category : StatementCategory.values()) {
      long executions = measurement.executionCount(category);
      if (executions > 0) {
        byCategory.put(category, executions);
      }
    }
    return new Counts(
        measurement.executionCount(),
        measurement.statementCount(),
        measurement.failedExecutionCount(),
        byCategory,
        measurement.isComplete() && measurement.isInstrumentationPresent(),
        measurement.isTruncated(),
        OptionalLong.of(measurement.elapsed().toNanos() / 1_000),
        OptionalLong.of(measurement.rowCount()),
        OptionalLong.of(measurement.valueCount()));
  }

  private static List<String> databases(List<Measurement> measurements) {
    SortedSet<String> products = new TreeSet<>();
    measurements.forEach(measurement -> products.addAll(measurement.databaseProducts()));
    return List.copyOf(products);
  }

  private static List<Statement> statements(
      List<Optional<Measurement>> measurements, Map<SqlShape, ShapeGrowth> growth) {
    // Shapes with growth come first, in the order of their relevance.
    Map<SqlShape, List<Optional<ShapeStatistics>>> byShape = new LinkedHashMap<>();
    growth.keySet().forEach(shape -> byShape.put(shape, new ArrayList<>()));
    measurements.forEach(measurement ->
        measurement.ifPresent(value ->
            value
                .shapes()
                .forEach(shape -> byShape.putIfAbsent(shape.shape(), new ArrayList<>()))));
    for (Optional<Measurement> measurement : measurements) {
      Map<SqlShape, ShapeStatistics> recorded = new LinkedHashMap<>();
      measurement.ifPresent(
          value -> value.shapes().forEach(shape -> recorded.put(shape.shape(), shape)));
      byShape.forEach((shape, values) -> values.add(Optional.ofNullable(recorded.get(shape))));
    }
    return byShape.entrySet().stream()
        .map(entry ->
            statement(
                entry.getKey(), entry.getValue(), Optional.ofNullable(growth.get(entry.getKey()))))
        .toList();
  }

  private static Statement statement(
      SqlShape shape, List<Optional<ShapeStatistics>> statistics, Optional<ShapeGrowth> growth) {
    long longest =
        statistics.stream()
            .flatMap(Optional::stream)
            .mapToLong(value -> value.longestExecution().toNanos() / 1_000)
            .max()
            .orElse(0);
    List<String> callSites =
        statistics.stream()
            .flatMap(Optional::stream)
            .flatMap(value -> value.callSites().stream())
            .map(CallSite::toString)
            .distinct()
            .sorted()
            .toList();
    return new Statement(
        shape.category(),
        shape.fingerprint(),
        shape.text(),
        statistics.stream()
            .map(value -> value.map(ShapeStatistics::executions).orElse(0L))
            .toList(),
        growth.map(value -> value.estimate().growth()),
        growth.map(ShapeGrowth::nPlusOne).orElse(false),
        OptionalLong.of(longest),
        callSites,
        statistics.stream().map(value -> value.map(ShapeStatistics::rows).orElse(0L)).toList(),
        statistics.stream().map(value -> value.map(ShapeStatistics::values).orElse(0L)).toList());
  }
}
