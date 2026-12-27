package me.batuhan.queryslope.core;

import java.time.Duration;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The immutable result of one capture.
 *
 * <p>Two units are kept apart. An <em>execution</em> is one call to a JDBC {@code execute} method,
 * which usually means one round trip. A <em>statement</em> is one unit of SQL work, so a batch of
 * 50 inserts is one execution with 50 statements.
 *
 * <p>Counts include failed executions and stay exact when {@link #isTruncated() details are
 * truncated}. Check {@link #isComplete()} before trusting a low count.
 *
 * @since 1.0.0
 */
public final class Measurement {

  private record Counts(long executions, long statements) {

    private static final Counts NONE = new Counts(0, 0);
  }

  private final Duration elapsed;
  private final Duration executionTime;
  private final Counts total;
  private final Map<StatementCategory, Counts> byCategory = new EnumMap<>(StatementCategory.class);
  private final long failedExecutions;
  private final long rows;
  private final long values;
  private final long batchExecutions;
  private final long batchEntries;
  private final List<QueryExecution> executions;
  private final List<ShapeStatistics> shapes;
  private final long droppedExecutionDetails;
  private final boolean shapesTruncated;
  private final long unattributedExecutions;
  private final long recordingFailures;
  private final boolean instrumentationPresent;
  private final SortedSet<String> databaseProducts;

  Measurement(ActiveCapture capture, Duration elapsed) {
    this.elapsed = elapsed;
    this.executionTime = capture.totals().duration();
    this.total = new Counts(capture.totals().executions(), capture.totals().statements());
    capture
        .totalsByCategory()
        .forEach((category, totals) ->
            byCategory.put(category, new Counts(totals.executions(), totals.statements())));
    this.failedExecutions = capture.totals().failures();
    this.rows = capture.totals().rows();
    this.values = capture.totals().values();
    this.batchExecutions = capture.batchExecutions();
    this.batchEntries = capture.batchEntries();
    this.executions = List.copyOf(capture.executions());
    this.shapes = capture.shapeStatistics();
    this.droppedExecutionDetails = capture.droppedDetails();
    this.shapesTruncated = capture.shapesTruncated();
    this.unattributedExecutions = capture.unattributedExecutions();
    this.recordingFailures = capture.recordingFailures();
    this.instrumentationPresent = ExecutionRecorder.isInstrumentationPresent();
    this.databaseProducts =
        Collections.unmodifiableSortedSet(new TreeSet<>(capture.databaseProducts()));
  }

  /**
   * {@return the wall-clock time of the measured work on a monotonic clock, including recording
   * overhead}
   */
  public Duration elapsed() {
    return elapsed;
  }

  /** {@return the time spent inside JDBC execute calls, excluding later row fetching} */
  public Duration executionTime() {
    return executionTime;
  }

  /** {@return the number of JDBC execute calls} */
  public long executionCount() {
    return total.executions();
  }

  /**
   * Returns the number of JDBC execute calls that contained a statement of the category. A batch
   * that mixes categories counts once for each of them.
   */
  public long executionCount(StatementCategory category) {
    return counts(category).executions();
  }

  /** {@return the number of submitted statements, counting every batch entry} */
  public long statementCount() {
    return total.statements();
  }

  /** {@return the number of submitted statements of one category, counting every batch entry} */
  public long statementCount(StatementCategory category) {
    return counts(category).statements();
  }

  /** {@return the number of JDBC execute calls that threw an exception} */
  public long failedExecutionCount() {
    return failedExecutions;
  }

  /**
   * Returns the number of rows that were read from the results of the measured executions while the
   * measurement was open. Every successful {@link java.sql.ResultSet#next()} counts as one row.
   *
   * <p>Rows that the database returned but nobody read are not included. Neither are generated
   * keys, cursors returned by stored procedures and rows reached by moving a scrollable result in
   * another way.
   *
   * @since 1.1.0
   */
  public long rowCount() {
    return rows;
  }

  /**
   * Returns the number of column values in the {@linkplain #rowCount() rows that were read}, which
   * is the number of rows times the number of columns of their result. Values count even if the
   * application did not ask for them, because the database sent them with the row.
   *
   * <p>Unlike the number of rows, this shows that a join repeats the columns of the parent for each
   * of its children. It does not consider how long the values are.
   *
   * @since 1.1.0
   */
  public long valueCount() {
    return values;
  }

  /** {@return the number of batch execute calls} */
  public long batchExecutionCount() {
    return batchExecutions;
  }

  /** {@return the number of statements submitted through batches} */
  public long batchEntryCount() {
    return batchEntries;
  }

  /**
   * {@return execution details in execution order, limited to the first ones if some were dropped}
   */
  public List<QueryExecution> executions() {
    return executions;
  }

  /** {@return totals per statement shape in order of first appearance} */
  public List<ShapeStatistics> shapes() {
    return shapes;
  }

  /**
   * Tells whether a {@link CaptureLimits limit} caused details to be dropped. Counts remain exact.
   */
  public boolean isTruncated() {
    return droppedExecutionDetails > 0 || shapesTruncated;
  }

  /** {@return the number of executions missing from {@link #executions()}} */
  public long droppedExecutionDetailCount() {
    return droppedExecutionDetails;
  }

  /**
   * Returns the number of executions seen on threads without a capture while this one was open.
   * They may belong to asynchronous work started by the measured code or to unrelated activity.
   */
  public long unattributedExecutionCount() {
    return unattributedExecutions;
  }

  /** {@return the number of executions that were counted but could not be described} */
  public long recordingFailureCount() {
    return recordingFailures;
  }

  /**
   * Tells whether the counts cover all activity the instrumentation could observe. A {@code false}
   * result means the measured work may have executed more than the counts show.
   *
   * <p>A {@code true} result does not prove that the data source was instrumented, nor that no work
   * continued on other threads after the capture closed.
   */
  public boolean isComplete() {
    return unattributedExecutions == 0 && recordingFailures == 0;
  }

  /**
   * Tells whether any data source in this JVM had been instrumented when the capture closed. If
   * not, a count of zero means that nothing was observed, not that nothing was executed.
   */
  public boolean isInstrumentationPresent() {
    return instrumentationPresent;
  }

  /** {@return the product names of the databases that received statements, if they are known} */
  public SortedSet<String> databaseProducts() {
    return databaseProducts;
  }

  private Counts counts(StatementCategory category) {
    return byCategory.getOrDefault(Objects.requireNonNull(category, "category"), Counts.NONE);
  }

  @Override
  public String toString() {
    StringBuilder text =
        new StringBuilder("Measurement[executions=")
            .append(total.executions())
            .append(", statements=")
            .append(total.statements())
            .append(", failed=")
            .append(failedExecutions)
            .append(", elapsed=")
            .append(elapsed);
    if (isTruncated()) {
      text.append(", truncated");
    }
    if (!isComplete()) {
      text.append(", incomplete (unattributed=")
          .append(unattributedExecutions)
          .append(", recordingFailures=")
          .append(recordingFailures)
          .append(')');
    }
    return text.append(']').toString();
  }
}
