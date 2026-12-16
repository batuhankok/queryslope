package me.batuhan.queryslope.analysis;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Pattern;
import me.batuhan.queryslope.analysis.QueryFinding.Type;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.ShapeStatistics;
import me.batuhan.queryslope.core.SqlShape;
import me.batuhan.queryslope.core.StatementCategory;

/**
 * Finds repeated and slow queries in a single measurement.
 *
 * <p>Repetition alone is not an N+1 problem. A {@code SELECT} is suspected only if it ran at least
 * a minimum number of times with at least as many different parameters, and does not load several
 * keys at once. One measurement cannot tell whether the count depends on the dataset, which is what
 * {@link ScalingAnalysis} checks. Statements whose text was omitted are not examined, because they
 * cannot be told apart.
 *
 * @since 1.0.0
 */
public final class QueryFindings {

  /** The default number of executions from which a query counts as repeated. */
  public static final int DEFAULT_MIN_REPETITIONS = 5;

  private static final Pattern SEVERAL_KEYS =
      Pattern.compile("\\b(in ?\\(\\?, \\.\\.\\.\\)|any ?\\(\\?\\)|array_contains ?\\(\\?)");

  private QueryFindings() {}

  /**
   * Finds queries that ran repeatedly.
   *
   * @param minRepetitions the number of executions from which a query counts as repeated, at least
   *     2
   */
  public static List<QueryFinding> repeated(Measurement measurement, int minRepetitions) {
    if (minRepetitions < 2) {
      throw new IllegalArgumentException("minRepetitions must be at least 2");
    }
    return measurement.shapes().stream()
        .filter(statistics -> statistics.shape().category() == StatementCategory.SELECT)
        .filter(statistics -> statistics.shape().isIdentifiable())
        .filter(statistics -> statistics.executions() >= minRepetitions)
        .map(statistics -> classify(statistics, minRepetitions))
        .toList();
  }

  /** Finds queries whose longest execution took more than the threshold. */
  public static List<QueryFinding> slow(Measurement measurement, Duration threshold) {
    List<QueryFinding> findings = new ArrayList<>();
    for (ShapeStatistics statistics : measurement.shapes()) {
      if (statistics.longestExecution().compareTo(threshold) > 0) {
        findings.add(
            new QueryFinding(
                Type.SLOW_QUERY,
                statistics,
                "The longest execution took "
                    + statistics.longestExecution().toMillis()
                    + " ms. The threshold is "
                    + threshold.toMillis()
                    + " ms."));
      }
    }
    return List.copyOf(findings);
  }

  private static QueryFinding classify(ShapeStatistics statistics, int minRepetitions) {
    long executions = statistics.executions();
    OptionalLong distinctInputs = statistics.distinctInputs();
    if (distinctInputs.isPresent() && distinctInputs.getAsLong() == 1) {
      return new QueryFinding(
          Type.REPEATED_IDENTICAL_QUERY,
          statistics,
          "Executed " + executions + " times with the same parameters.");
    }
    if (loadsSeveralKeys(statistics.shape())) {
      return new QueryFinding(
          Type.REPEATED_BATCH_LOOKUP,
          statistics,
          "Executed " + executions + " times, loading several keys each time.");
    }
    if (distinctInputs.isEmpty()) {
      return new QueryFinding(
          Type.SUSPECTED_N_PLUS_ONE,
          statistics,
          "Executed " + executions + " times with parameters that could not be compared.");
    }
    String explanation =
        "Executed "
            + executions
            + " times with "
            + distinctInputs.getAsLong()
            + " different parameters.";
    return new QueryFinding(
        distinctInputs.getAsLong() >= minRepetitions
            ? Type.SUSPECTED_N_PLUS_ONE
            : Type.REPEATED_QUERY,
        statistics,
        explanation);
  }

  /** Recognizes {@code IN} lists and the array parameters that Hibernate uses instead. */
  static boolean loadsSeveralKeys(SqlShape shape) {
    return shape.text().map(text -> SEVERAL_KEYS.matcher(text).find()).orElse(false);
  }
}
