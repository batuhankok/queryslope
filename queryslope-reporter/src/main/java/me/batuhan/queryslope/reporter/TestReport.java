package me.batuhan.queryslope.reporter;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.SortedMap;
import java.util.TreeMap;
import me.batuhan.queryslope.analysis.Growth;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.core.StatementCategory;

/**
 * The recorded result of one test.
 *
 * @param module the module that contains the test, or an empty string
 * @param id identifies the test within its module across runs, for example {@code
 *     com.example.OrderServiceTest#shouldLoadOrders(int)}
 * @param kind what was measured
 * @param outcome the functional outcome of the test, independent of its query limits
 * @param failureType the exception class of a failed test. Messages are left out, because they may
 *     contain application data
 * @param databases the product names of the databases that were used
 * @param limits the query limits by name
 * @param policy the policy of a scaling test
 * @param violations the violated limits and policies. They do not influence the outcome
 * @param growth the growth of all queries of a scaling test
 * @param samples the measurements, ordered by size if they have one
 * @param statements the statement shapes of all samples
 * @since 1.0.0
 */
public record TestReport(
    String module,
    String id,
    Kind kind,
    Outcome outcome,
    Optional<String> failureType,
    List<String> databases,
    SortedMap<String, Integer> limits,
    Optional<Policy> policy,
    List<String> violations,
    Optional<TotalGrowth> growth,
    List<Sample> samples,
    List<Statement> statements) {

  /** What was measured. */
  public enum Kind {
    /** The body of a test with query limits. */
    LIMITS,
    /** One explicit measurement for each dataset size. */
    SCALING,
    /** Explicit measurements of a test without limits, in execution order. */
    MEASUREMENT
  }

  /** The functional outcome of a test. */
  public enum Outcome {
    PASSED,
    FAILED,
    ABORTED
  }

  /** The policy of a scaling test. */
  public record Policy(
      boolean failOnNPlusOne,
      boolean failOnInconclusive,
      OptionalDouble maxQueryGrowthRatio,
      OptionalDouble maxRowsPerRecord,
      OptionalDouble maxValuesPerRecord) {

    /** Creates a policy that does not limit the number of rows and values. */
    public Policy(
        boolean failOnNPlusOne, boolean failOnInconclusive, OptionalDouble maxQueryGrowthRatio) {
      this(
          failOnNPlusOne,
          failOnInconclusive,
          maxQueryGrowthRatio,
          OptionalDouble.empty(),
          OptionalDouble.empty());
    }
  }

  /** The growth of the total number of queries. */
  public record TotalGrowth(Growth type, double queriesPerRecord, String explanation) {}

  /**
   * One measurement.
   *
   * @param size the dataset size of a scaling test
   * @param status whether the sample was measured
   * @param counts the counts, which are present if and only if the sample was measured
   */
  public record Sample(OptionalInt size, Status status, Optional<Counts> counts) {}

  /**
   * The counts of one measurement.
   *
   * @param executions the number of JDBC executions
   * @param statements the number of statements, counting every batch entry
   * @param failedExecutions the number of executions that failed
   * @param executionsByCategory the number of executions for each category that occurred
   * @param complete whether all observed executions belong to the measurement
   * @param truncated whether details were dropped
   * @param elapsedMicros the wall-clock time, or empty in a baseline
   * @param rows the number of rows that were read, or empty in a report of version 1.0
   * @param values the number of column values in these rows, or empty in a report of version 1.0
   */
  public record Counts(
      long executions,
      long statements,
      long failedExecutions,
      SortedMap<StatementCategory, Long> executionsByCategory,
      boolean complete,
      boolean truncated,
      OptionalLong elapsedMicros,
      OptionalLong rows,
      OptionalLong values) {

    public Counts {
      executionsByCategory = Collections.unmodifiableSortedMap(new TreeMap<>(executionsByCategory));
    }

    /** Creates counts without the numbers of rows and values. */
    public Counts(
        long executions,
        long statements,
        long failedExecutions,
        SortedMap<StatementCategory, Long> executionsByCategory,
        boolean complete,
        boolean truncated,
        OptionalLong elapsedMicros) {
      this(
          executions,
          statements,
          failedExecutions,
          executionsByCategory,
          complete,
          truncated,
          elapsedMicros,
          OptionalLong.empty(),
          OptionalLong.empty());
    }
  }

  /**
   * One statement shape.
   *
   * @param category the kind of statement
   * @param fingerprint identifies the shape, or empty for statements that could not be normalized
   * @param text the redacted text, or empty if it was omitted
   * @param executions the number of executions for each sample, in the order of the samples.
   *     Samples without a measurement have 0
   * @param growth the growth of a scaling test
   * @param nPlusOne whether the statement repeats for each record
   * @param longestMicros the longest execution, or empty in a baseline
   * @param callSites the code locations that executed the statement, if they were recorded
   * @param rows the number of rows that were read for each sample, in the order of the samples, or
   *     an empty list in a report of version 1.0
   * @param values the number of column values in these rows, like the rows
   */
  public record Statement(
      StatementCategory category,
      Optional<String> fingerprint,
      Optional<String> text,
      List<Long> executions,
      Optional<Growth> growth,
      boolean nPlusOne,
      OptionalLong longestMicros,
      List<String> callSites,
      List<Long> rows,
      List<Long> values) {

    public Statement {
      executions = List.copyOf(executions);
      callSites = List.copyOf(callSites);
      rows = List.copyOf(rows);
      values = List.copyOf(values);
    }

    /** Creates a statement without the numbers of rows and values. */
    public Statement(
        StatementCategory category,
        Optional<String> fingerprint,
        Optional<String> text,
        List<Long> executions,
        Optional<Growth> growth,
        boolean nPlusOne,
        OptionalLong longestMicros,
        List<String> callSites) {
      this(
          category,
          fingerprint,
          text,
          executions,
          growth,
          nPlusOne,
          longestMicros,
          callSites,
          List.of(),
          List.of());
    }

    /** {@return the redacted text or a placeholder} */
    public String label() {
      return text.orElse("<" + category + " text omitted>");
    }
  }

  public TestReport {
    databases = List.copyOf(databases);
    limits = Collections.unmodifiableSortedMap(new TreeMap<>(limits));
    violations = List.copyOf(violations);
    samples = List.copyOf(samples);
    statements = List.copyOf(statements);
  }

  /** {@return the identifier including the module, which is unique in a report} */
  public String key() {
    return module.isEmpty() ? id : module + ":" + id;
  }

  /** {@return the class and method name without package and parameter types} */
  public String shortName() {
    int hash = id.indexOf('#');
    String name = id;
    int parameters = id.indexOf('(');
    if (parameters > 0) {
      name = id.substring(0, parameters) + id.substring(id.lastIndexOf(')') + 1);
    }
    return hash < 0 ? name : name.substring(id.lastIndexOf('.', hash) + 1);
  }

  TestReport withoutVolatileDetails() {
    return new TestReport(
        module,
        id,
        kind,
        outcome,
        failureType,
        databases,
        limits,
        policy,
        violations,
        growth,
        samples.stream()
            .map(sample ->
                new Sample(
                    sample.size(), sample.status(), sample.counts().map(TestReport::withoutTime)))
            .toList(),
        statements.stream()
            .map(statement ->
                new Statement(
                    statement.category(),
                    statement.fingerprint(),
                    statement.text(),
                    statement.executions(),
                    statement.growth(),
                    statement.nPlusOne(),
                    OptionalLong.empty(),
                    List.of(),
                    statement.rows(),
                    statement.values()))
            .sorted(
                Comparator.comparing(Statement::category)
                    .thenComparing(statement -> statement.fingerprint().orElse(""))
                    .thenComparing(Statement::label))
            .toList());
  }

  private static Counts withoutTime(Counts counts) {
    return new Counts(
        counts.executions(),
        counts.statements(),
        counts.failedExecutions(),
        counts.executionsByCategory(),
        counts.complete(),
        counts.truncated(),
        OptionalLong.empty(),
        counts.rows(),
        counts.values());
  }
}
