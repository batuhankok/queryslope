package me.batuhan.queryslope.core;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Entry point for instrumentation modules. Applications use {@link QuerySlope} instead.
 *
 * <p>Call {@link #start()} right before an execution and {@link InFlight#finish} right after it, on
 * the same thread. Neither method throws because of a recording problem, so instrumentation cannot
 * change the outcome of the observed call.
 *
 * @since 1.0.0
 */
public final class ExecutionRecorder {

  private ExecutionRecorder() {}

  /**
   * Marks the start of an execution on the current thread.
   *
   * <p>If the thread has no open capture while other threads do, the execution is reported to them
   * through {@link Measurement#unattributedExecutionCount()}.
   *
   * @return a handle that must be finished
   */
  public static InFlight start() {
    ActiveCapture capture = ActiveCapture.current();
    if (capture == null) {
      ActiveCapture.reportUnattributedExecution();
      return InFlight.IGNORED;
    }
    return new InFlight(capture, System.nanoTime());
  }

  /** An execution that has started but not finished. */
  public static final class InFlight {

    private static final InFlight IGNORED = new InFlight(null, 0);

    private final ActiveCapture capture;
    private final long startNanos;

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
      capture.record(sql, durationNanos, failure);
    }
  }
}
