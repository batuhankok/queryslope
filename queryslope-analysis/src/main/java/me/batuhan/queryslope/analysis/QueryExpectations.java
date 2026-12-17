package me.batuhan.queryslope.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import me.batuhan.queryslope.analysis.QueryFinding.Type;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.StatementCategory;

/**
 * Limits for one measurement. Instances are immutable.
 *
 * <p>Limits count JDBC executions, so a batch counts once. Statements that could not be classified
 * count against every limit and violate {@link #noWrites()} and {@link #noDeletes()}, because they
 * may do anything.
 *
 * <p>A measurement that is not {@linkplain Measurement#isComplete() complete}, or that was taken
 * without an instrumented data source, violates every set of expectations.
 *
 * @since 1.0.0
 */
public final class QueryExpectations {

  private static final QueryExpectations NONE =
      new QueryExpectations(List.of(), new TreeMap<>(), false);

  private final List<Function<Measurement, Optional<String>>> rules;
  private final SortedMap<String, Integer> limits;
  private final boolean incompleteAllowed;

  private QueryExpectations(
      List<Function<Measurement, Optional<String>>> rules,
      SortedMap<String, Integer> limits,
      boolean incompleteAllowed) {
    this.rules = rules;
    this.limits = Collections.unmodifiableSortedMap(limits);
    this.incompleteAllowed = incompleteAllowed;
  }

  public static QueryExpectations none() {
    return NONE;
  }

  public boolean isEmpty() {
    return rules.isEmpty();
  }

  /**
   * Returns the configured limits by name, for example {@code maxQueries=2}. Rules that reject
   * every occurrence have the value 0, and {@code noNPlusOne} has its minimum number of
   * repetitions.
   */
  public SortedMap<String, Integer> limits() {
    return limits;
  }

  /**
   * Accepts measurements although other threads executed statements at the same time. The limits
   * then apply to the measured thread only.
   */
  public QueryExpectations allowIncomplete() {
    return new QueryExpectations(rules, limits, true);
  }

  public QueryExpectations maxQueries(int limit) {
    return limit(
        "maxQueries", limit, limit == 1 ? "query" : "queries", Measurement::executionCount);
  }

  public QueryExpectations maxSelects(int limit) {
    return limit("maxSelects", limit, StatementCategory.SELECT);
  }

  public QueryExpectations maxInserts(int limit) {
    return limit("maxInserts", limit, StatementCategory.INSERT);
  }

  public QueryExpectations maxUpdates(int limit) {
    return limit("maxUpdates", limit, StatementCategory.UPDATE);
  }

  public QueryExpectations noDeletes() {
    return none(
        "noDeletes", "DELETE statements", StatementCategory.DELETE, StatementCategory.UNKNOWN);
  }

  /** Rejects every statement that modifies rows or the schema, or that calls a procedure. */
  public QueryExpectations noWrites() {
    return none(
        "noWrites",
        "writes",
        StatementCategory.INSERT,
        StatementCategory.UPDATE,
        StatementCategory.DELETE,
        StatementCategory.MERGE,
        StatementCategory.DDL,
        StatementCategory.CALL,
        StatementCategory.UNKNOWN);
  }

  /**
   * Rejects {@linkplain QueryFinding.Type#SUSPECTED_N_PLUS_ONE suspected N+1 problems}.
   *
   * @param minRepetitions the number of executions from which a query is suspicious
   */
  public QueryExpectations noNPlusOne(int minRepetitions) {
    return with(
        "noNPlusOne",
        minRepetitions,
        measurement -> {
          List<QueryFinding> suspects =
              QueryFindings.repeated(measurement, minRepetitions).stream()
                  .filter(finding -> finding.type() == Type.SUSPECTED_N_PLUS_ONE)
                  .toList();
          if (suspects.isEmpty()) {
            return Optional.empty();
          }
          StringBuilder text = new StringBuilder("Expected no N+1 queries but found ");
          text.append(suspects.size()).append(suspects.size() == 1 ? " suspect." : " suspects.");
          for (QueryFinding suspect : suspects) {
            text.append("\n  ")
                .append(suspect.explanation())
                .append(' ')
                .append(suspect.statistics().shape());
          }
          return Optional.of(text.toString());
        });
  }

  /**
   * Checks a measurement.
   *
   * @return one message per violated expectation, or an empty list
   */
  public List<String> violations(Measurement measurement) {
    List<String> violations = new ArrayList<>();
    unreliable(measurement, incompleteAllowed).ifPresent(violations::add);
    for (Function<Measurement, Optional<String>> rule : rules) {
      rule.apply(measurement).ifPresent(violations::add);
    }
    return List.copyOf(violations);
  }

  /**
   * Checks a measurement.
   *
   * @throws QueryLimitError if an expectation is violated. The message lists the recorded
   *     statements
   */
  public void verify(Measurement measurement) {
    List<String> violations = violations(measurement);
    if (!violations.isEmpty()) {
      throw new QueryLimitError(
          String.join("\n", violations) + "\n\n" + MeasurementFormatter.describe(measurement),
          violations);
    }
  }

  static Optional<String> unreliable(Measurement measurement, boolean incompleteAllowed) {
    if (!measurement.isInstrumentationPresent()) {
      return Optional.of(
          "No data source is instrumented, so no queries could be recorded."
              + " Wrap it with QuerySlopeDataSource.wrap or use @EnableQuerySlope.");
    }
    if (measurement.recordingFailureCount() > 0) {
      return Optional.of(
          "Executions that could not be described: " + measurement.recordingFailureCount() + ".");
    }
    if (measurement.unattributedExecutionCount() > 0 && !incompleteAllowed) {
      return Optional.of(
          "The measurement is incomplete. Executions on other threads without a measurement: "
              + measurement.unattributedExecutionCount()
              + ".");
    }
    return Optional.empty();
  }

  private QueryExpectations limit(String name, int limit, StatementCategory category) {
    return limit(
        name,
        limit,
        category + (limit == 1 ? " execution" : " executions"),
        measurement ->
            measurement.executionCount(category)
                + measurement.executionCount(StatementCategory.UNKNOWN));
  }

  private QueryExpectations limit(
      String name, int limit, String subject, Function<Measurement, Long> count) {
    if (limit < 0) {
      throw new IllegalArgumentException("The limit for " + subject + " must not be negative");
    }
    return with(
        name,
        limit,
        measurement -> {
          long actual = count.apply(measurement);
          return actual <= limit
              ? Optional.empty()
              : Optional.of(
                  "Expected at most " + limit + " " + subject + " but recorded " + actual + ".");
        });
  }

  private QueryExpectations none(String name, String subject, StatementCategory... categories) {
    return with(
        name,
        0,
        measurement -> {
          List<String> found = new ArrayList<>();
          for (StatementCategory category : categories) {
            long statements = measurement.statementCount(category);
            if (statements > 0) {
              found.add(statements + " " + category);
            }
          }
          return found.isEmpty()
              ? Optional.empty()
              : Optional.of(
                  "Expected no " + subject + " but recorded " + String.join(", ", found) + ".");
        });
  }

  private QueryExpectations with(
      String name, int value, Function<Measurement, Optional<String>> rule) {
    List<Function<Measurement, Optional<String>>> extendedRules = new ArrayList<>(rules);
    extendedRules.add(rule);
    SortedMap<String, Integer> extendedLimits = new TreeMap<>(limits);
    extendedLimits.put(name, value);
    return new QueryExpectations(List.copyOf(extendedRules), extendedLimits, incompleteAllowed);
  }
}
