package me.batuhan.queryslope.core;

import java.sql.SQLException;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Describes a failed execution without its message, because drivers put values and SQL into
 * messages.
 *
 * @param exceptionType the class name of the exception
 * @param sqlState the five character SQLSTATE, or empty when missing or malformed
 * @since 1.0.0
 */
public record ExecutionFailure(String exceptionType, Optional<String> sqlState) {

  private static final Pattern SQL_STATE = Pattern.compile("[0-9A-Z]{5}");

  static ExecutionFailure of(Throwable failure) {
    String state = failure instanceof SQLException sqlException ? sqlException.getSQLState() : null;
    return new ExecutionFailure(
        failure.getClass().getName(),
        Optional.ofNullable(state).filter(value -> SQL_STATE.matcher(value).matches()));
  }
}
