package me.batuhan.queryslope.core;

/**
 * Measured work without a result.
 *
 * @param <X> the exception type the work may throw
 * @since 1.0.0
 */
@FunctionalInterface
public interface ThrowingRunnable<X extends Throwable> {

  void run() throws X;
}
