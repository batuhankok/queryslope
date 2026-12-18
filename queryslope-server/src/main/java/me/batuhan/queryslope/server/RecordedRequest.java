package me.batuhan.queryslope.server;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import me.batuhan.queryslope.core.Measurement;

/**
 * One HTTP request and the queries of the thread that handled it.
 *
 * <p>The record has no place for paths, parameters, headers or bodies, because they may contain
 * confidential data.
 *
 * @param startedAt when the request arrived
 * @param method the HTTP method
 * @param route the template of the matched route, for example {@code /orders/{id}}. Empty if no
 *     route matched
 * @param status the response status, or empty if it was not final when the measurement ended
 * @param asynchronous whether the request continued on another thread. The measurement then covers
 *     only the part before that
 * @param failureType the class of the exception that left the application, if any
 * @param measurement the recorded queries
 * @since 1.0.0
 */
public record RecordedRequest(
    Instant startedAt,
    String method,
    Optional<String> route,
    OptionalInt status,
    boolean asynchronous,
    Optional<String> failureType,
    Measurement measurement) {

  public RecordedRequest {
    Objects.requireNonNull(startedAt, "startedAt");
    Objects.requireNonNull(method, "method");
    Objects.requireNonNull(route, "route");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(failureType, "failureType");
    Objects.requireNonNull(measurement, "measurement");
  }
}
