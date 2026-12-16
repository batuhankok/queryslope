package me.batuhan.queryslope.core;

import java.util.Objects;

/**
 * Measures the SQL executed by a callback.
 *
 * <pre>{@code
 * Measurement measurement = QuerySlope.measure(() -> orderService.listOrders());
 * }</pre>
 *
 * <p>A capture starts when the callback starts and ends when it returns or throws. Work outside the
 * callback, such as fixture setup, is never included. Only statements that run through an
 * instrumented data source are visible.
 *
 * <h2>Threads</h2>
 *
 * <p>A capture belongs to the thread that opened it. Captures on different threads do not affect
 * each other. Executions on a thread without a capture are not counted. Every capture open at that
 * moment reports them through {@link Measurement#unattributedExecutionCount()} and becomes
 * {@linkplain Measurement#isComplete() incomplete}, unless the thread was {@linkplain
 * ExecutionRecorder#excludeCurrentThread() excluded}. Two situations stay invisible: asynchronous
 * work that starts its SQL after the callback returned, and work on another thread that opened its
 * own capture.
 *
 * <h2>Nesting</h2>
 *
 * <p>A nested capture sees only its own callback. The enclosing capture includes the nested
 * executions, since they are part of its callback.
 *
 * @since 1.0.0
 */
public final class QuerySlope {

  private QuerySlope() {}

  /**
   * Measures work without a result.
   *
   * @throws X the original exception if the work fails
   */
  public static <X extends Throwable> Measurement measure(ThrowingRunnable<X> work) throws X {
    return measure(CaptureOptions.DEFAULT, work);
  }

  /**
   * Measures work without a result, using custom options.
   *
   * @throws X the original exception if the work fails
   */
  public static <X extends Throwable> Measurement measure(
      CaptureOptions options, ThrowingRunnable<X> work) throws X {
    Objects.requireNonNull(work, "work");
    return QuerySlope.<Void, X>capture(
            options,
            () -> {
              work.run();
              return null;
            })
        .measurement();
  }

  /**
   * Measures work and keeps its result.
   *
   * @throws X the original exception if the work fails
   */
  public static <T, X extends Throwable> Captured<T> capture(ThrowingSupplier<T, X> work) throws X {
    return capture(CaptureOptions.DEFAULT, work);
  }

  /**
   * Measures work and keeps its result, using custom options.
   *
   * @throws X the original exception if the work fails
   */
  public static <T, X extends Throwable> Captured<T> capture(
      CaptureOptions options, ThrowingSupplier<T, X> work) throws X {
    Objects.requireNonNull(options, "options");
    Objects.requireNonNull(work, "work");
    ActiveCapture capture = ActiveCapture.open(options);
    T value;
    Measurement measurement;
    try {
      value = work.get();
    } finally {
      measurement = capture.close();
    }
    return new Captured<>(value, measurement);
  }

  /**
   * Measures work that may fail. Nothing is rethrown, including errors such as {@link
   * AssertionError}, so inspect {@link Attempt#failure()}.
   */
  public static <T> Attempt<T> attempt(ThrowingSupplier<T, ?> work) {
    return attempt(CaptureOptions.DEFAULT, work);
  }

  /**
   * Measures work that may fail, using custom options. Nothing is rethrown, including errors such
   * as {@link AssertionError}, so inspect {@link Attempt#failure()}.
   */
  public static <T> Attempt<T> attempt(CaptureOptions options, ThrowingSupplier<T, ?> work) {
    Objects.requireNonNull(options, "options");
    Objects.requireNonNull(work, "work");
    ActiveCapture capture = ActiveCapture.open(options);
    T value = null;
    Throwable failure = null;
    try {
      value = work.get();
    } catch (Throwable e) {
      failure = e;
    }
    return new Attempt<>(value, failure, capture.close());
  }
}
