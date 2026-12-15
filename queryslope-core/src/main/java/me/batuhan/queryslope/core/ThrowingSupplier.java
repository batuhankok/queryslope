package me.batuhan.queryslope.core;

/**
 * Measured work that returns a value.
 *
 * @param <T> the result type
 * @param <X> the exception type the work may throw
 * @since 1.0.0
 */
@FunctionalInterface
public interface ThrowingSupplier<T, X extends Throwable> {

  T get() throws X;
}
