package me.batuhan.queryslope.spring.boot;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.BooleanSupplier;
import me.batuhan.queryslope.core.Attempt;
import me.batuhan.queryslope.core.CaptureOptions;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.server.RecordedRequest;
import me.batuhan.queryslope.server.RequestHistory;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Measures each request on the thread that handles it.
 *
 * <p>Spring Boot registers a plain filter bean for the initial dispatch only. Error pages and the
 * completion of asynchronous requests are separate dispatches and are not measured.
 */
final class RequestRecordingFilter implements Filter, Ordered {

  private static final Set<String> METHODS =
      Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE");

  private final CaptureOptions options;
  private final RequestHistory history;
  private final BooleanSupplier enabled;

  RequestRecordingFilter(CaptureOptions options, RequestHistory history, BooleanSupplier enabled) {
    this.options = options;
    this.history = history;
    this.enabled = enabled;
  }

  /** Runs early to include the queries of other filters, for example for authentication. */
  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE + 10;
  }

  @Override
  public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
      throws IOException, ServletException {
    if (!enabled.getAsBoolean()
        || !(request instanceof HttpServletRequest httpRequest)
        || !(response instanceof HttpServletResponse httpResponse)) {
      chain.doFilter(request, response);
      return;
    }
    Instant startedAt = Instant.now();
    Attempt<Void> attempt =
        QuerySlope.attempt(
            options,
            () -> {
              chain.doFilter(request, response);
              return null;
            });
    history.add(describe(startedAt, httpRequest, httpResponse, attempt));
    if (attempt.failure().isPresent()) {
      rethrow(attempt.failure().get());
    }
  }

  private static RecordedRequest describe(
      Instant startedAt,
      HttpServletRequest request,
      HttpServletResponse response,
      Attempt<Void> attempt) {
    boolean asynchronous = request.isAsyncStarted();
    Optional<String> failureType = attempt.failure().map(RequestRecordingFilter::typeOf);
    OptionalInt status;
    if (asynchronous) {
      status = OptionalInt.empty();
    } else if (failureType.isPresent() && !response.isCommitted()) {
      // The container sets the status of an unhandled exception after this filter has returned.
      status = OptionalInt.of(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    } else {
      status = OptionalInt.of(response.getStatus());
    }
    // Only the template is recorded. The path itself may contain confidential values.
    Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    return new RecordedRequest(
        startedAt,
        METHODS.contains(request.getMethod()) ? request.getMethod() : "OTHER",
        Optional.ofNullable(route).map(Object::toString),
        status,
        asynchronous,
        failureType,
        attempt.measurement());
  }

  /** Spring wraps exceptions of controllers, and only the original type is informative. */
  private static String typeOf(Throwable failure) {
    boolean wrapped = failure instanceof ServletException && failure.getCause() != null;
    return (wrapped ? failure.getCause() : failure).getClass().getName();
  }

  /** The chain declares the checked exceptions, so anything else is unchecked. */
  private static void rethrow(Throwable failure) throws IOException, ServletException {
    if (failure instanceof IOException exception) {
      throw exception;
    }
    if (failure instanceof ServletException exception) {
      throw exception;
    }
    if (failure instanceof RuntimeException exception) {
      throw exception;
    }
    if (failure instanceof Error error) {
      throw error;
    }
    throw new ServletException(failure);
  }
}
