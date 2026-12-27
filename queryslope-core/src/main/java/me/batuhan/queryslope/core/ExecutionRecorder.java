package me.batuhan.queryslope.core;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Entry point for instrumentation and test framework modules. Applications use {@link QuerySlope}
 * instead.
 *
 * <p>Instrumentation calls {@link #start()} right before an execution and {@link InFlight#finish}
 * right after it, on the same thread. Neither method throws because of a recording problem, so
 * instrumentation cannot change the outcome of the observed call.
 *
 * @since 1.0.0
 */
public final class ExecutionRecorder {

  private static volatile boolean instrumentationPresent;

  private ExecutionRecorder() {}

  /**
   * Announces that a data source was instrumented. Measurements taken before the first call report
   * that {@linkplain Measurement#isInstrumentationPresent() instrumentation is missing}.
   */
  public static void registerInstrumentation() {
    instrumentationPresent = true;
  }

  static boolean isInstrumentationPresent() {
    return instrumentationPresent;
  }

  /**
   * Marks the start of an execution on the current thread.
   *
   * <p>If the thread has no open capture while other threads do, the execution is reported to them
   * through {@link Measurement#unattributedExecutionCount()}, unless the thread is {@linkplain
   * #excludeCurrentThread() excluded}.
   *
   * @return a handle that must be finished
   */
  public static InFlight start() {
    ActiveCapture capture = ActiveCapture.current();
    if (capture == null) {
      if (!ThreadExclusion.isActive()) {
        ActiveCapture.reportUnattributedExecution();
      }
      return InFlight.IGNORED;
    }
    return new InFlight(capture, System.nanoTime());
  }

  /**
   * Declares that executions of the current thread outside a capture are unrelated to captures on
   * other threads. Test frameworks use this for fixtures, so that tests running in parallel do not
   * make each other's measurements incomplete.
   *
   * @return the exclusion, which must be closed on the same thread. Exclusions may be nested
   */
  public static ThreadExclusion excludeCurrentThread() {
    return ThreadExclusion.open();
  }

  /** An execution that has started but not finished. */
  public static final class InFlight {

    private static final InFlight IGNORED = new InFlight(null, 0);

    private final ActiveCapture capture;
    private final long startNanos;
    private volatile List<ActiveCapture.Totals> rowTotals = List.of();

    private InFlight(ActiveCapture capture, long startNanos) {
      this.capture = capture;
      this.startNanos = startNanos;
    }

    /**
     * Records the execution in the capture that was open when it started, and in all enclosing
     * captures.
     *
     * @param sql supplies the executed SQL. Only called when a capture is open, after the clock
     *     stopped
     * @param failure the exception the execution threw, or {@code null} if it succeeded
     */
    public void finish(Supplier<ExecutedSql> sql, Throwable failure) {
      if (capture == null) {
        return;
      }
      long durationNanos = System.nanoTime() - startNanos;
      Objects.requireNonNull(sql, "sql");
      rowTotals = capture.record(sql, startNanos, durationNanos, failure);
    }

    /**
     * Tells whether a capture records this execution. If not, there is no need to observe its
     * result.
     *
     * @since 1.1.0
     */
    public boolean isRecorded() {
      return capture != null;
    }

    /**
     * Counts one row that was read from the result of this execution. Rows read after a capture
     * closed are not part of its measurement. Any thread may call this method after {@link
     * #finish}.
     *
     * @param columns the number of columns of the result
     * @since 1.1.0
     */
    public void rowRead(int columns) {
      for (ActiveCapture.Totals totals : rowTotals) {
        totals.addRow(columns);
      }
    }
  }
}
