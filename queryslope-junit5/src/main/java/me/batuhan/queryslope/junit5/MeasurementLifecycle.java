package me.batuhan.queryslope.junit5;

import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Lets a framework integration prepare and finish measurements, for example to flush pending
 * writes.
 *
 * @since 1.0.0
 */
public interface MeasurementLifecycle {

  /** Runs right before a measurement starts. Statements executed here are not measured. */
  void beforeMeasurement();

  /**
   * Runs after the measured code returned normally. Statements executed here are still measured.
   */
  void beforeMeasurementEnds();

  /** Applies a lifecycle to all measurements of a test class or test method. */
  static void register(ExtensionContext context, MeasurementLifecycle lifecycle) {
    TestMeasurements.store(context).put(MeasurementLifecycle.class, lifecycle);
  }
}
