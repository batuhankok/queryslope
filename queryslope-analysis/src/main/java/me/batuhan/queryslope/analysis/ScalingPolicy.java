package me.batuhan.queryslope.analysis;

import java.util.OptionalDouble;

/**
 * Decides which scaling results are violations.
 *
 * @param failOnNPlusOne whether a {@code SELECT} that repeats per record is a violation
 * @param failOnInconclusive whether a total that cannot be classified is a violation
 * @param maxQueryGrowthRatio the largest accepted ratio between the query counts of the largest and
 *     the smallest size above 0, or empty to accept any ratio
 * @since 1.0.0
 */
public record ScalingPolicy(
    boolean failOnNPlusOne, boolean failOnInconclusive, OptionalDouble maxQueryGrowthRatio) {

  /** Rejects N+1 queries and inconclusive results, and does not limit the growth ratio. */
  public static final ScalingPolicy DEFAULT = new ScalingPolicy(true, true, OptionalDouble.empty());

  public ScalingPolicy {
    if (maxQueryGrowthRatio.isPresent() && !(maxQueryGrowthRatio.getAsDouble() >= 1)) {
      throw new IllegalArgumentException("maxQueryGrowthRatio must be at least 1");
    }
  }
}
