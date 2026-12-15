package me.batuhan.queryslope.core;

import java.util.Objects;

/**
 * The value returned by measured work together with its measurement.
 *
 * @param <T> the value type
 * @param value the value, which may be {@code null}
 * @param measurement the measurement
 * @since 1.0.0
 */
public record Captured<T>(T value, Measurement measurement) {

  public Captured {
    Objects.requireNonNull(measurement, "measurement");
  }

  @Override
  public String toString() {
    // The value is application data and must not end up in logs or reports.
    return "Captured[measurement=" + measurement + "]";
  }
}
