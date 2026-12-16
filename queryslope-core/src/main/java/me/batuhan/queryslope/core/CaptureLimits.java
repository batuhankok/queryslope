package me.batuhan.queryslope.core;

/**
 * Bounds the memory one capture may use.
 *
 * <p>Limits drop details, never counts. {@link Measurement#isTruncated()} reports when that
 * happened. Every limit must be positive.
 *
 * @param maxExecutionDetails the most execution details to keep. A batch of statements counts once
 *     per distinct shape it contains. The number of compared inputs and of call site lookups is
 *     bounded by the same value
 * @param maxShapes the most distinct shapes to keep
 * @param maxShapeLength the longest normalized text to keep, in characters
 * @since 1.0.0
 */
public record CaptureLimits(int maxExecutionDetails, int maxShapes, int maxShapeLength) {

  /** Generous limits for tests: 10,000 execution details, 1,000 shapes, 10,000 characters. */
  public static final CaptureLimits DEFAULT = new CaptureLimits(10_000, 1_000, 10_000);

  public CaptureLimits {
    if (maxExecutionDetails < 1 || maxShapes < 1 || maxShapeLength < 1) {
      throw new IllegalArgumentException("Capture limits must be positive");
    }
  }
}
