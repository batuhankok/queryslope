package me.batuhan.queryslope.analysis;

import me.batuhan.queryslope.core.Measurement;

/**
 * Entry point for fluent assertions.
 *
 * <pre>{@code
 * assertThat(measurement).hasAtMostQueries(2).hasNoWrites();
 * }</pre>
 *
 * @since 1.0.0
 */
public final class QuerySlopeAssertions {

  private QuerySlopeAssertions() {}

  public static MeasurementAssert assertThat(Measurement measurement) {
    return new MeasurementAssert(measurement, QueryExpectations.none());
  }
}
