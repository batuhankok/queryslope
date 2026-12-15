package me.batuhan.queryslope.core;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import me.batuhan.queryslope.core.SqlShape.Omission;

/**
 * The mutable state behind one capture. Only the thread that opened it touches it, apart from
 * {@link #unattributedExecutions}.
 */
final class ActiveCapture {

  private static final ThreadLocal<ActiveCapture> CURRENT = new ThreadLocal<>();
  private static final Set<ActiveCapture> OPEN = ConcurrentHashMap.newKeySet();

  private final CaptureLimits limits;
  private final ActiveCapture parent;
  private final long startNanos;
  private final AtomicLong unattributedExecutions = new AtomicLong();
  private final List<QueryExecution> executions = new ArrayList<>();
  private final Map<SqlShape, Totals> totalsByShape = new LinkedHashMap<>();
  private final Map<StatementCategory, Totals> totalsByCategory =
      new EnumMap<>(StatementCategory.class);
  private final Totals totals = new Totals();
  private int remainingDetails;
  private int identifiedShapes;
  private boolean shapesTruncated;
  private long droppedDetails;
  private long batchExecutions;
  private long batchEntries;
  private long recordingFailures;

  private ActiveCapture(CaptureLimits limits, ActiveCapture parent) {
    this.limits = limits;
    this.parent = parent;
    this.remainingDetails = limits.maxExecutionDetails();
    this.startNanos = System.nanoTime();
  }

  static ActiveCapture current() {
    return CURRENT.get();
  }

  static void reportUnattributedExecution() {
    for (ActiveCapture capture : OPEN) {
      capture.unattributedExecutions.incrementAndGet();
    }
  }

  static ActiveCapture open(CaptureLimits limits) {
    ActiveCapture capture = new ActiveCapture(limits, CURRENT.get());
    OPEN.add(capture);
    CURRENT.set(capture);
    return capture;
  }

  Measurement close() {
    Duration elapsed = Duration.ofNanos(System.nanoTime() - startNanos);
    OPEN.remove(this);
    if (parent == null) {
      CURRENT.remove();
    } else {
      CURRENT.set(parent);
    }
    return new Measurement(this, elapsed);
  }

  void record(Supplier<ExecutedSql> sql, long durationNanos, Throwable failure) {
    ExecutedSql executed = null;
    try {
      executed = sql.get();
    } catch (RuntimeException e) {
      // Leave the observed call alone. The measurement reports the gap instead.
    }
    for (ActiveCapture capture = this; capture != null; capture = capture.parent) {
      capture.add(executed, durationNanos, failure);
    }
  }

  private void add(ExecutedSql executed, long durationNanos, Throwable failure) {
    Map<SqlShape, Integer> entriesByShape = new LinkedHashMap<>();
    boolean batch = executed != null && executed.batch;
    if (executed == null) {
      recordingFailures++;
      entriesByShape.put(SqlShape.omitted(StatementCategory.UNKNOWN, Omission.UNSUPPORTED), 1);
    } else {
      for (String statement : executed.statements) {
        SqlShape shape = admit(shapeOf(statement, executed.syntax));
        entriesByShape.merge(shape, executed.entriesPerStatement, Integer::sum);
      }
    }

    int entries = 0;
    Map<StatementCategory, Integer> entriesByCategory = new EnumMap<>(StatementCategory.class);
    for (Map.Entry<SqlShape, Integer> entry : entriesByShape.entrySet()) {
      entries += entry.getValue();
      entriesByCategory.merge(entry.getKey().category(), entry.getValue(), Integer::sum);
      totalsByShape
          .computeIfAbsent(entry.getKey(), shape -> new Totals())
          .add(entry.getValue(), durationNanos, failure);
    }
    entriesByCategory.forEach((category, count) ->
        totalsByCategory
            .computeIfAbsent(category, key -> new Totals())
            .add(count, durationNanos, failure));
    totals.add(entries, durationNanos, failure);
    if (batch) {
      batchExecutions++;
      batchEntries += entries;
    }
    keepDetails(entriesByShape.keySet(), batch, entries, durationNanos, failure);
  }

  private SqlShape shapeOf(String statement, SqlSyntax syntax) {
    try {
      return SqlShape.of(statement, syntax, limits.maxShapeLength());
    } catch (RuntimeException e) {
      recordingFailures++;
      return SqlShape.omitted(StatementCategory.UNKNOWN, Omission.UNSUPPORTED);
    }
  }

  /** Groups new shapes by category once the limit is reached. */
  private SqlShape admit(SqlShape shape) {
    if (!shape.isIdentifiable() || totalsByShape.containsKey(shape)) {
      return shape;
    }
    if (identifiedShapes >= limits.maxShapes()) {
      shapesTruncated = true;
      return SqlShape.omitted(shape.category(), Omission.LIMIT_REACHED);
    }
    identifiedShapes++;
    // Reserve the entry now so that a batch repeating the shape finds it.
    totalsByShape.put(shape, new Totals());
    return shape;
  }

  private void keepDetails(
      Set<SqlShape> shapes, boolean batch, int entries, long durationNanos, Throwable failure) {
    int cost = Math.max(1, shapes.size());
    // Once one execution is dropped, drop the rest so that the details remain a gapless prefix.
    if (droppedDetails > 0 || cost > remainingDetails) {
      droppedDetails++;
      return;
    }
    remainingDetails -= cost;
    executions.add(
        new QueryExecution(
            totals.executions,
            List.copyOf(shapes),
            batch,
            entries,
            Duration.ofNanos(durationNanos),
            Optional.ofNullable(failure).map(ExecutionFailure::of)));
  }

  List<QueryExecution> executions() {
    return executions;
  }

  List<ShapeStatistics> shapeStatistics() {
    return totalsByShape.entrySet().stream()
        .map(entry -> entry.getValue().toStatistics(entry.getKey()))
        .toList();
  }

  Map<StatementCategory, Totals> totalsByCategory() {
    return totalsByCategory;
  }

  Totals totals() {
    return totals;
  }

  long batchExecutions() {
    return batchExecutions;
  }

  long batchEntries() {
    return batchEntries;
  }

  long droppedDetails() {
    return droppedDetails;
  }

  boolean shapesTruncated() {
    return shapesTruncated;
  }

  long unattributedExecutions() {
    return unattributedExecutions.get();
  }

  long recordingFailures() {
    return recordingFailures;
  }

  static final class Totals {

    private long executions;
    private long statements;
    private long failures;
    private long durationNanos;

    private void add(int entries, long nanos, Throwable failure) {
      executions++;
      statements += entries;
      durationNanos += nanos;
      if (failure != null) {
        failures++;
      }
    }

    long executions() {
      return executions;
    }

    long statements() {
      return statements;
    }

    long failures() {
      return failures;
    }

    Duration duration() {
      return Duration.ofNanos(durationNanos);
    }

    private ShapeStatistics toStatistics(SqlShape shape) {
      return new ShapeStatistics(shape, executions, statements, failures, duration());
    }
  }
}
