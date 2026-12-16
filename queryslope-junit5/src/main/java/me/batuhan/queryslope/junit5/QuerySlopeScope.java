package me.batuhan.queryslope.junit5;

import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.ThrowingRunnable;
import me.batuhan.queryslope.core.ThrowingSupplier;

/**
 * Measures a part of a test method. Declare it as a parameter of the method.
 *
 * <p>It behaves like {@link me.batuhan.queryslope.core.QuerySlope} and additionally runs the {@link
 * MeasurementLifecycle} of the framework integration. With Spring, pending changes of the fixture
 * are written before the measurement starts, and pending changes of the measured code before it
 * ends.
 *
 * <p>In a {@link QueryScalingTest} it can be used once per invocation.
 *
 * @since 1.0.0
 */
public interface QuerySlopeScope {

  /**
   * Measures work and keeps its result.
   *
   * @throws X the original exception if the work fails
   */
  <T, X extends Throwable> Captured<T> capture(ThrowingSupplier<T, X> work) throws X;

  /**
   * Measures work without a result.
   *
   * @throws X the original exception if the work fails
   */
  default <X extends Throwable> Measurement measure(ThrowingRunnable<X> work) throws X {
    return this.<Void, X>capture(
            () -> {
              work.run();
              return null;
            })
        .measurement();
  }
}
