package me.batuhan.queryslope.core;

/**
 * Marks the current thread as unrelated to captures on other threads until it is closed.
 *
 * @see ExecutionRecorder#excludeCurrentThread()
 * @since 1.0.0
 */
public final class ThreadExclusion implements AutoCloseable {

  private static final ThreadLocal<Integer> DEPTH = new ThreadLocal<>();

  private boolean closed;

  private ThreadExclusion() {}

  static ThreadExclusion open() {
    Integer depth = DEPTH.get();
    DEPTH.set(depth == null ? 1 : depth + 1);
    return new ThreadExclusion();
  }

  static boolean isActive() {
    return DEPTH.get() != null;
  }

  @Override
  public void close() {
    if (closed) {
      return;
    }
    closed = true;
    Integer depth = DEPTH.get();
    if (depth == null || depth <= 1) {
      DEPTH.remove();
    } else {
      DEPTH.set(depth - 1);
    }
  }
}
