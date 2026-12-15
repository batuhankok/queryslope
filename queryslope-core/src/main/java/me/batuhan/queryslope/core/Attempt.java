package me.batuhan.queryslope.core;

import java.util.Objects;
import java.util.Optional;

/**
 * The outcome of measured work that was allowed to fail.
 *
 * @param <T> the value type
 * @since 1.0.0
 */
public final class Attempt<T> {

  private final T value;
  private final Throwable failure;
  private final Measurement measurement;

  Attempt(T value, Throwable failure, Measurement measurement) {
    this.value = value;
    this.failure = failure;
    this.measurement = Objects.requireNonNull(measurement, "measurement");
  }

  /** {@return the measurement, which covers everything up to a failure} */
  public Measurement measurement() {
    return measurement;
  }

  /** {@return the original exception, or empty if the work completed} */
  public Optional<Throwable> failure() {
    return Optional.ofNullable(failure);
  }

  /**
   * Returns the value produced by the work, which may be {@code null}.
   *
   * @throws IllegalStateException if the work failed, with the original exception as its cause
   */
  public T value() {
    if (failure != null) {
      throw new IllegalStateException("The measured work failed and produced no value", failure);
    }
    return value;
  }

  @Override
  public String toString() {
    // Exception messages may contain values, so only the type is safe to show.
    return "Attempt[failure="
        + (failure == null ? "none" : failure.getClass().getName())
        + ", measurement="
        + measurement
        + "]";
  }
}
