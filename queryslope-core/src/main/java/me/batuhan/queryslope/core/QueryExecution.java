package me.batuhan.queryslope.core;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * One JDBC execution, which is one call to an {@code execute} method.
 *
 * @param sequence the position within the capture, starting at 1
 * @param shapes the distinct shapes sent by the call. Several for a batch of different statements,
 *     none for an empty one
 * @param batch whether the call executed a batch
 * @param statements the number of statements submitted: 1 outside a batch, otherwise the batch
 *     entries
 * @param duration the time spent in the call, excluding later result set iteration
 * @param failure the failure, or empty if the call succeeded
 * @since 1.0.0
 */
public record QueryExecution(
    long sequence,
    List<SqlShape> shapes,
    boolean batch,
    int statements,
    Duration duration,
    Optional<ExecutionFailure> failure) {

  public QueryExecution {
    shapes = List.copyOf(shapes);
  }
}
