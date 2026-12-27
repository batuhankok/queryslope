package me.batuhan.queryslope.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.core.CallSite;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.ShapeStatistics;
import me.batuhan.queryslope.core.SqlShape;
import me.batuhan.queryslope.core.StatementCategory;

/**
 * Compares measurements of the same work for growing datasets.
 *
 * <p>A {@code SELECT} is an N+1 query if its executions grow {@linkplain GrowthEstimate in
 * proportion to the size or faster}, with more than {@value #MIN_N_PLUS_ONE_RATE} executions per
 * record. A query that loads several keys at once must reach {@value GrowthEstimate#LINEAR_RATE}
 * executions per record, so that batch fetching is accepted.
 *
 * <p>{@code SELECT} and unclassified statements whose text was omitted cannot be told apart. If
 * their total grows linearly or faster, the analysis reports that an N+1 query cannot be ruled out.
 *
 * <p>The result does not depend on the order of the samples. Timings are reported but never
 * evaluated.
 *
 * @since 1.0.0
 */
public final class ScalingAnalysis {

  static final double MIN_N_PLUS_ONE_RATE = 0.1;

  private static final int MAX_REPORTED_SHAPES = 10;

  private final List<ScalingSample> samples;
  private final GrowthEstimate total;
  private final List<ShapeGrowth> shapes;
  private final OptionalDouble rowsPerRecord;
  private final OptionalDouble valuesPerRecord;
  private final List<String> violations;

  private ScalingAnalysis(
      List<ScalingSample> samples,
      GrowthEstimate total,
      List<ShapeGrowth> shapes,
      OptionalDouble rowsPerRecord,
      OptionalDouble valuesPerRecord,
      List<String> violations) {
    this.samples = samples;
    this.total = total;
    this.shapes = shapes;
    this.rowsPerRecord = rowsPerRecord;
    this.valuesPerRecord = valuesPerRecord;
    this.violations = violations;
  }

  /**
   * Analyzes samples.
   *
   * @param samples one sample for every requested size, in any order
   * @throws IllegalArgumentException if a size occurs twice
   */
  public static ScalingAnalysis of(Collection<ScalingSample> samples, ScalingPolicy policy) {
    SortedMap<Integer, ScalingSample> bySize = new TreeMap<>();
    for (ScalingSample sample : samples) {
      if (bySize.put(sample.size(), sample) != null) {
        throw new IllegalArgumentException("Size " + sample.size() + " occurs more than once");
      }
    }
    SortedMap<Integer, Measurement> measurements = new TreeMap<>();
    bySize.forEach(
        (size, sample) -> sample.measurement().ifPresent(value -> measurements.put(size, value)));

    GrowthEstimate total = estimateTotal(bySize.values(), measurements);
    List<ShapeGrowth> shapes = growthByShape(measurements);
    return new ScalingAnalysis(
        List.copyOf(bySize.values()),
        total,
        shapes,
        perRecord(measurements, Measurement::rowCount),
        perRecord(measurements, Measurement::valueCount),
        violations(bySize.values(), measurements, total, shapes, policy));
  }

  /** {@return the samples ordered by size} */
  public List<ScalingSample> samples() {
    return samples;
  }

  /** {@return the growth of the total number of JDBC executions} */
  public GrowthEstimate total() {
    return total;
  }

  /** {@return the growth of every statement shape, N+1 queries first and then by executions} */
  public List<ShapeGrowth> shapes() {
    return shapes;
  }

  /**
   * Returns how many additional rows were read for each additional record between the smallest and
   * the largest measured size above 0, or empty if fewer than two such sizes were measured. The
   * rows of all statements are added up, so related records count as well.
   *
   * @see Measurement#rowCount()
   * @since 1.1.0
   */
  public OptionalDouble rowsPerRecord() {
    return rowsPerRecord;
  }

  /**
   * Returns how many additional column values were read for each additional record, calculated like
   * {@link #rowsPerRecord()}. Joining a collection repeats the columns of the parent in every row,
   * which increases this number but not necessarily the number of rows.
   *
   * @see Measurement#valueCount()
   * @since 1.1.0
   */
  public OptionalDouble valuesPerRecord() {
    return valuesPerRecord;
  }

  /** {@return one message per violation of the policy, or an empty list} */
  public List<String> violations() {
    return violations;
  }

  /**
   * Checks the policy.
   *
   * @param name describes the measured work in the failure message
   * @throws QueryLimitError if the policy is violated. The message contains {@link #describe()}
   */
  public void verify(String name) {
    if (!violations.isEmpty()) {
      throw new QueryLimitError(
          "Query scaling check failed for "
              + name
              + "\n\n"
              + String.join("\n", violations)
              + "\n\n"
              + describe(),
          violations);
    }
  }

  /** Renders the samples and the growing statements as plain text. */
  public String describe() {
    StringBuilder text = new StringBuilder();
    text.append(row("size", "queries", "selects", "statements", "rows", "values", "ms"));
    for (ScalingSample sample : samples) {
      text.append('\n')
          .append(
              sample
                  .measurement()
                  .map(measurement ->
                      row(
                          sample.size(),
                          measurement.executionCount(),
                          measurement.executionCount(StatementCategory.SELECT),
                          measurement.statementCount(),
                          measurement.rowCount(),
                          measurement.valueCount(),
                          measurement.elapsed().toMillis()))
                  .orElseGet(() ->
                      String.format(
                          Locale.ROOT, "%8d  %s", sample.size(), describe(sample.status()))));
    }
    text.append("\n\nGrowth: ").append(total.growth()).append(". ").append(total.explanation());
    if (rowsPerRecord.isPresent() && valuesPerRecord.isPresent()) {
      text.append(
          String.format(
              Locale.ROOT,
              "\nEach additional record reads %.2f rows with %.2f values.",
              rowsPerRecord.getAsDouble(),
              valuesPerRecord.getAsDouble()));
    }
    List<ShapeGrowth> growing =
        shapes.stream().filter(shape -> shape.estimate().growth() != Growth.CONSTANT).toList();
    for (ShapeGrowth shape : growing.subList(0, Math.min(growing.size(), MAX_REPORTED_SHAPES))) {
      text.append("\n\n")
          .append(shape.nPlusOne() ? "N+1 query" : shape.estimate().growth() + " query");
      text.append(": ").append(shape.shape());
      text.append("\n  executions by size: ").append(describeCounts(shape.executionsBySize()));
      text.append("\n  ").append(shape.estimate().explanation());
      text.append(MeasurementFormatter.describeCallSites(shape.callSites()));
    }
    if (growing.size() > MAX_REPORTED_SHAPES) {
      text.append("\n\nand ")
          .append(growing.size() - MAX_REPORTED_SHAPES)
          .append(" more growing statements");
    }
    return text.toString();
  }

  private static GrowthEstimate estimateTotal(
      Collection<ScalingSample> samples, SortedMap<Integer, Measurement> measurements) {
    if (measurements.size() < samples.size()) {
      return new GrowthEstimate(Growth.INCONCLUSIVE, 0, "Not every requested size was measured.");
    }
    SortedMap<Integer, Long> counts = new TreeMap<>();
    measurements.forEach((size, measurement) -> counts.put(size, measurement.executionCount()));
    return GrowthEstimate.of(counts);
  }

  private static List<ShapeGrowth> growthByShape(SortedMap<Integer, Measurement> measurements) {
    Set<SqlShape> shapes = new LinkedHashSet<>();
    measurements
        .values()
        .forEach(measurement ->
            measurement.shapes().stream()
                .map(ShapeStatistics::shape)
                .filter(SqlShape::isIdentifiable)
                .forEach(shapes::add));
    List<ShapeGrowth> result = new ArrayList<>();
    for (SqlShape shape : shapes) {
      SortedMap<Integer, Long> counts = new TreeMap<>();
      List<CallSite> callSites = List.of();
      for (Map.Entry<Integer, Measurement> entry : measurements.entrySet()) {
        Optional<ShapeStatistics> statistics =
            entry.getValue().shapes().stream()
                .filter(value -> value.shape().equals(shape))
                .findFirst();
        counts.put(entry.getKey(), statistics.map(ShapeStatistics::executions).orElse(0L));
        callSites = statistics.map(ShapeStatistics::callSites).orElse(List.of());
      }
      GrowthEstimate estimate = GrowthEstimate.of(counts);
      result.add(
          new ShapeGrowth(
              shape,
              Collections.unmodifiableSortedMap(counts),
              estimate,
              isNPlusOne(shape, estimate),
              callSites));
    }
    result.sort(ScalingAnalysis::compareByRelevance);
    return List.copyOf(result);
  }

  private static int compareByRelevance(ShapeGrowth left, ShapeGrowth right) {
    int byNPlusOne = Boolean.compare(right.nPlusOne(), left.nPlusOne());
    if (byNPlusOne != 0) {
      return byNPlusOne;
    }
    int byExecutions = Long.compare(executionsAtLargestSize(right), executionsAtLargestSize(left));
    return byExecutions != 0
        ? byExecutions
        : left.shape().fingerprint().orElse("").compareTo(right.shape().fingerprint().orElse(""));
  }

  private static long executionsAtLargestSize(ShapeGrowth shape) {
    return shape.executionsBySize().get(shape.executionsBySize().lastKey());
  }

  private static boolean isNPlusOne(SqlShape shape, GrowthEstimate estimate) {
    if (shape.category() != StatementCategory.SELECT) {
      return false;
    }
    return switch (estimate.growth()) {
      case LINEAR, SUPERLINEAR -> true;
      case BATCHED ->
          estimate.queriesPerRecord() > MIN_N_PLUS_ONE_RATE
              && !QueryFindings.loadsSeveralKeys(shape);
      case CONSTANT, INCONCLUSIVE -> false;
    };
  }

  private static List<String> violations(
      Collection<ScalingSample> samples,
      SortedMap<Integer, Measurement> measurements,
      GrowthEstimate total,
      List<ShapeGrowth> shapes,
      ScalingPolicy policy) {
    List<String> violations = new ArrayList<>();
    for (ScalingSample sample : samples) {
      if (sample.status() != Status.MEASURED && sample.status() != Status.ABORTED) {
        violations.add("Size " + sample.size() + ": " + describe(sample.status()) + ".");
      }
      sample
          .measurement()
          .flatMap(measurement -> QueryExpectations.unreliable(measurement, false))
          .ifPresent(problem -> violations.add("Size " + sample.size() + ": " + problem));
    }
    if (!measurements.isEmpty()
        && measurements.values().stream().allMatch(value -> value.executionCount() == 0)) {
      violations.add("No queries recorded for any size.");
    }
    if (policy.failOnNPlusOne()) {
      long count = shapes.stream().filter(ShapeGrowth::nPlusOne).count();
      if (count > 0) {
        violations.add(
            count
                + (count == 1 ? " query repeats" : " queries repeat")
                + " for each record (N+1).");
      }
      Growth unreadable = GrowthEstimate.of(unreadableExecutions(measurements)).growth();
      if (unreadable == Growth.LINEAR || unreadable == Growth.SUPERLINEAR) {
        violations.add(
            "Statements whose text was omitted grow with each record, so an N+1 query cannot be"
                + " ruled out.");
      }
    }
    if (policy.failOnInconclusive() && total.growth() == Growth.INCONCLUSIVE) {
      violations.add("The growth is inconclusive. " + total.explanation());
    }
    policy
        .maxQueryGrowthRatio()
        .ifPresent(limit -> checkRatio(measurements, limit).ifPresent(violations::add));
    policy
        .maxRowsPerRecord()
        .ifPresent(limit ->
            checkPerRecord("rows", perRecord(measurements, Measurement::rowCount), limit)
                .ifPresent(violations::add));
    policy
        .maxValuesPerRecord()
        .ifPresent(limit ->
            checkPerRecord("values", perRecord(measurements, Measurement::valueCount), limit)
                .ifPresent(violations::add));
    return List.copyOf(violations);
  }

  private static SortedMap<Integer, Long> unreadableExecutions(
      SortedMap<Integer, Measurement> measurements) {
    SortedMap<Integer, Long> counts = new TreeMap<>();
    measurements.forEach((size, measurement) ->
        counts.put(
            size,
            measurement.shapes().stream()
                .filter(statistics -> !statistics.shape().isIdentifiable())
                .filter(statistics -> mayBeSelect(statistics.shape().category()))
                .mapToLong(ShapeStatistics::executions)
                .sum()));
    return counts;
  }

  private static boolean mayBeSelect(StatementCategory category) {
    return category == StatementCategory.SELECT || category == StatementCategory.UNKNOWN;
  }

  private static Optional<String> checkRatio(
      SortedMap<Integer, Measurement> measurements, double limit) {
    SortedMap<Integer, Measurement> positive = measurements.tailMap(1);
    if (positive.size() < 2) {
      return Optional.of("The query growth ratio needs two measured sizes above 0.");
    }
    long first = positive.get(positive.firstKey()).executionCount();
    long last = positive.get(positive.lastKey()).executionCount();
    // Growth from zero has no finite ratio, so it exceeds every limit.
    if (last <= first * limit) {
      return Optional.empty();
    }
    return Optional.of(
        String.format(
            Locale.ROOT,
            "Expected the query count to grow at most %.1f times but it grew from %d to %d.",
            limit,
            first,
            last));
  }

  private static OptionalDouble perRecord(
      SortedMap<Integer, Measurement> measurements, ToLongFunction<Measurement> count) {
    SortedMap<Integer, Measurement> positive = measurements.tailMap(1);
    if (positive.size() < 2) {
      return OptionalDouble.empty();
    }
    int smallest = positive.firstKey();
    int largest = positive.lastKey();
    double added =
        count.applyAsLong(positive.get(largest)) - count.applyAsLong(positive.get(smallest));
    return OptionalDouble.of(added / (largest - smallest));
  }

  private static Optional<String> checkPerRecord(String unit, OptionalDouble actual, double limit) {
    if (actual.isEmpty()) {
      return Optional.of(
          "The number of " + unit + " for each record needs two measured sizes above 0.");
    }
    if (actual.getAsDouble() <= limit) {
      return Optional.empty();
    }
    return Optional.of(
        String.format(
            Locale.ROOT,
            "Expected at most %.2f %s for each additional record but read %.2f.",
            limit,
            unit,
            actual.getAsDouble()));
  }

  private static String describe(Status status) {
    return switch (status) {
      case MEASURED -> "measured";
      case FAILED -> "the test failed";
      case ABORTED -> "the test was aborted";
      case NOT_MEASURED -> "the test did not measure anything";
      case NOT_RUN -> "the test did not run";
    };
  }

  private static String describeCounts(SortedMap<Integer, Long> counts) {
    return counts.entrySet().stream()
        .map(entry -> entry.getKey() + "=" + entry.getValue())
        .collect(Collectors.joining(", "));
  }

  private static String row(Object... columns) {
    return String.format(Locale.ROOT, "%8s  %8s  %8s  %10s  %8s  %8s  %6s", columns);
  }
}
