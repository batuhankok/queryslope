package me.batuhan.queryslope.analysis;

import java.util.OptionalDouble;

/**
 * Decides which scaling results are violations.
 *
 * @param failOnNPlusOne whether a {@code SELECT} that repeats per record is a violation
 * @param failOnInconclusive whether a total that cannot be classified is a violation
 * @param maxQueryGrowthRatio the largest accepted ratio between the query counts of the largest and
 *     the smallest size above 0, or empty to accept any ratio
 * @param maxRowsPerRecord the largest accepted number of {@linkplain
 *     ScalingAnalysis#rowsPerRecord() rows for each record}, or empty to accept any number
 * @param maxValuesPerRecord the largest accepted number of {@linkplain
 *     ScalingAnalysis#valuesPerRecord() values for each record}, or empty to accept any number
 * @since 1.0.0
 */
public record ScalingPolicy(
    boolean failOnNPlusOne,
    boolean failOnInconclusive,
    OptionalDouble maxQueryGrowthRatio,
    OptionalDouble maxRowsPerRecord,
    OptionalDouble maxValuesPerRecord) {

  /** Rejects N+1 queries and inconclusive results, and has no other limits. */
  public static final ScalingPolicy DEFAULT = new ScalingPolicy(true, true, OptionalDouble.empty());

  public ScalingPolicy {
    if (maxQueryGrowthRatio.isPresent() && !(maxQueryGrowthRatio.getAsDouble() >= 1)) {
      throw new IllegalArgumentException("maxQueryGrowthRatio must be at least 1");
    }
    requirePositive("maxRowsPerRecord", maxRowsPerRecord);
    requirePositive("maxValuesPerRecord", maxValuesPerRecord);
  }

  private static void requirePositive(String name, OptionalDouble limit) {
    if (limit.isPresent() && !(limit.getAsDouble() > 0)) {
      throw new IllegalArgumentException(name + " must be greater than 0");
    }
  }

  /** Creates a policy that does not limit the number of rows and values. */
  public ScalingPolicy(
      boolean failOnNPlusOne, boolean failOnInconclusive, OptionalDouble maxQueryGrowthRatio) {
    this(
        failOnNPlusOne,
        failOnInconclusive,
        maxQueryGrowthRatio,
        OptionalDouble.empty(),
        OptionalDouble.empty());
  }
}
