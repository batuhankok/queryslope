package me.batuhan.queryslope.analysis;

import java.util.Objects;
import java.util.Optional;
import me.batuhan.queryslope.core.Measurement;

/**
 * The outcome of running the measured work with one dataset size.
 *
 * @param size the dataset size
 * @param status what happened
 * @param measurement the measurement, which is present if and only if the status is {@link
 *     Status#MEASURED}
 * @since 1.0.0
 */
public record ScalingSample(int size, Status status, Optional<Measurement> measurement) {

  /** What happened to a sample. */
  public enum Status {

    /** The work was measured and completed. */
    MEASURED,

    /** The test failed, so its measurement is not used. */
    FAILED,

    /** The test was aborted, for example by an assumption. */
    ABORTED,

    /** The test completed without measuring anything. */
    NOT_MEASURED,

    /** The test did not run. */
    NOT_RUN
  }

  public ScalingSample {
    Objects.requireNonNull(status, "status");
    if (size < 0) {
      throw new IllegalArgumentException("size must not be negative");
    }
    if (measurement.isPresent() != (status == Status.MEASURED)) {
      throw new IllegalArgumentException("Only a measured sample has a measurement");
    }
  }

  public static ScalingSample measured(int size, Measurement measurement) {
    return new ScalingSample(size, Status.MEASURED, Optional.of(measurement));
  }

  public static ScalingSample missing(int size, Status status) {
    return new ScalingSample(size, status, Optional.empty());
  }
}
