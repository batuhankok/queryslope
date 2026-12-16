package me.batuhan.queryslope.analysis;

import java.util.Objects;
import me.batuhan.queryslope.core.Measurement;

/**
 * Fluent assertions for one measurement. See {@link QueryExpectations} for the exact rules.
 *
 * <p>Every assertion also fails if the measurement is incomplete or if no data source is
 * instrumented.
 *
 * @since 1.0.0
 */
public final class MeasurementAssert {

  private final Measurement measurement;
  private final QueryExpectations base;

  MeasurementAssert(Measurement measurement, QueryExpectations base) {
    this.measurement = Objects.requireNonNull(measurement, "measurement");
    this.base = base;
  }

  /**
   * Limits the following assertions to the measured thread, ignoring statements on other threads.
   */
  public MeasurementAssert allowingIncompleteMeasurement() {
    return new MeasurementAssert(measurement, base.allowIncomplete());
  }

  public MeasurementAssert hasAtMostQueries(int limit) {
    return verify(base.maxQueries(limit));
  }

  public MeasurementAssert hasAtMostSelects(int limit) {
    return verify(base.maxSelects(limit));
  }

  public MeasurementAssert hasAtMostInserts(int limit) {
    return verify(base.maxInserts(limit));
  }

  public MeasurementAssert hasAtMostUpdates(int limit) {
    return verify(base.maxUpdates(limit));
  }

  public MeasurementAssert hasNoDeletes() {
    return verify(base.noDeletes());
  }

  public MeasurementAssert hasNoWrites() {
    return verify(base.noWrites());
  }

  public MeasurementAssert hasNoNPlusOne() {
    return hasNoNPlusOne(QueryFindings.DEFAULT_MIN_REPETITIONS);
  }

  /**
   * Rejects suspected N+1 problems.
   *
   * @param minRepetitions the number of executions from which a query is suspicious
   */
  public MeasurementAssert hasNoNPlusOne(int minRepetitions) {
    return verify(base.noNPlusOne(minRepetitions));
  }

  private MeasurementAssert verify(QueryExpectations expectations) {
    expectations.verify(measurement);
    return this;
  }
}
