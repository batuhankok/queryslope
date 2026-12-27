package me.batuhan.queryslope.core;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import me.batuhan.queryslope.core.SqlShape.Omission;

/**
 * The mutable state behind one capture. Only the thread that opened it touches it, apart from
 * {@link #unattributedExecutions} and the number of rows and values.
 */
final class ActiveCapture {

  private static final ThreadLocal<ActiveCapture> CURRENT = new ThreadLocal<>();
  private static final Set<ActiveCapture> OPEN = ConcurrentHashMap.newKeySet();

  private static final int MAX_CALL_SITES_PER_SHAPE = 5;

  private final CaptureOptions options;
  private final CaptureLimits limits;
  private final ActiveCapture parent;
  private final long startNanos;
  private final AtomicLong unattributedExecutions = new AtomicLong();
  private final List<QueryExecution> executions = new ArrayList<>();
  private final Map<SqlShape, Totals> totalsByShape = new LinkedHashMap<>();
  private final Map<StatementCategory, Totals> totalsByCategory =
      new EnumMap<>(StatementCategory.class);
  private final Totals totals = new Totals();
  private final SortedSet<String> databaseProducts = new TreeSet<>();
  private int remainingDetails;
  private int remainingDigests;
  private int remainingCallSiteLookups;
  private int identifiedShapes;
  private boolean shapesTruncated;
  private long droppedDetails;
  private long batchExecutions;
  private long batchEntries;
  private long recordingFailures;

  private ActiveCapture(CaptureOptions options, ActiveCapture parent) {
    this.options = options;
    this.limits = options.limits();
    this.parent = parent;
    this.remainingDetails = limits.maxExecutionDetails();
    this.remainingDigests = limits.maxExecutionDetails();
    this.remainingCallSiteLookups = limits.maxExecutionDetails();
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

  static ActiveCapture open(CaptureOptions options) {
    ActiveCapture capture = new ActiveCapture(options, CURRENT.get());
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

  /** Returns the totals that count the rows of the execution's result. */
  List<Totals> record(
      Supplier<ExecutedSql> sql, long executionStartNanos, long durationNanos, Throwable failure) {
    ExecutedSql executed = null;
    try {
      executed = sql.get();
    } catch (RuntimeException e) {
      // Leave the observed call alone. The measurement reports the gap instead.
    }
    List<Totals> rowTotals = new ArrayList<>();
    for (ActiveCapture capture = this; capture != null; capture = capture.parent) {
      capture.add(executed, executionStartNanos, durationNanos, failure, rowTotals);
    }
    return rowTotals;
  }

  private void add(
      ExecutedSql executed,
      long executionStartNanos,
      long durationNanos,
      Throwable failure,
      List<Totals> rowTotals) {
    Map<SqlShape, Integer> entriesByShape = new LinkedHashMap<>();
    boolean batch = executed != null && executed.batch;
    if (executed == null) {
      recordingFailures++;
      entriesByShape.put(SqlShape.omitted(StatementCategory.UNKNOWN, Omission.UNSUPPORTED), 1);
    } else {
      if (executed.database != null) {
        databaseProducts.add(executed.database);
      }
      for (String statement : executed.statements) {
        SqlShape shape = admit(shapeOf(statement, executed.syntax));
        entriesByShape.merge(shape, executed.entriesPerStatement, Integer::sum);
      }
    }

    Optional<InputDigest> digest = digest(executed);
    Optional<CallSiteLocator.Location> location = locateCaller();
    int entries = 0;
    Map<StatementCategory, Integer> entriesByCategory = new EnumMap<>(StatementCategory.class);
    for (Map.Entry<SqlShape, Integer> entry : entriesByShape.entrySet()) {
      entries += entry.getValue();
      entriesByCategory.merge(entry.getKey().category(), entry.getValue(), Integer::sum);
      Totals shapeTotals = totalsByShape.computeIfAbsent(entry.getKey(), shape -> new Totals());
      shapeTotals.add(entry.getValue(), durationNanos, failure);
      recordInput(shapeTotals, digest);
      location.ifPresent(shapeTotals::addCallSite);
      rowTotals.add(shapeTotals);
    }
    rowTotals.add(totals);
    entriesByCategory.forEach((category, count) ->
        totalsByCategory
            .computeIfAbsent(category, key -> new Totals())
            .add(count, durationNanos, failure));
    totals.add(entries, durationNanos, failure);
    if (batch) {
      batchExecutions++;
      batchEntries += entries;
    }
    keepDetails(
        entriesByShape.keySet(), batch, entries, executionStartNanos, durationNanos, failure);
  }

  private static Optional<InputDigest> digest(ExecutedSql executed) {
    if (executed == null || executed.parameters == null) {
      return Optional.empty();
    }
    try {
      return InputDigest.of(executed.statements.get(0), executed.parameters);
    } catch (RuntimeException e) {
      // Parameter types of the application may fail to describe themselves.
      return Optional.empty();
    }
  }

  private void recordInput(Totals shapeTotals, Optional<InputDigest> digest) {
    Set<InputDigest> inputs = shapeTotals.inputs;
    if (inputs == null || (digest.isPresent() && inputs.contains(digest.get()))) {
      return;
    }
    if (digest.isEmpty() || remainingDigests == 0) {
      shapeTotals.inputs = null;
    } else {
      inputs.add(digest.get());
      remainingDigests--;
    }
  }

  private Optional<CallSiteLocator.Location> locateCaller() {
    if (options.applicationPackages().isEmpty() || remainingCallSiteLookups == 0) {
      return Optional.empty();
    }
    remainingCallSiteLookups--;
    return CallSiteLocator.locate(options.applicationPackages());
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
      Set<SqlShape> shapes,
      boolean batch,
      int entries,
      long executionStartNanos,
      long durationNanos,
      Throwable failure) {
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
            Duration.ofNanos(executionStartNanos - startNanos),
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

  SortedSet<String> databaseProducts() {
    return databaseProducts;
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
    private long longestNanos;

    /** Results may be read on another thread than the one that executed the statement. */
    private final AtomicLong rows = new AtomicLong();

    private final AtomicLong values = new AtomicLong();

    /** Becomes {@code null} once the number of distinct inputs can no longer be determined. */
    private Set<InputDigest> inputs = new HashSet<>();

    private final Map<CallSiteLocator.Location, Long> callSites = new LinkedHashMap<>();

    private void add(int entries, long nanos, Throwable failure) {
      executions++;
      statements += entries;
      durationNanos += nanos;
      longestNanos = Math.max(longestNanos, nanos);
      if (failure != null) {
        failures++;
      }
    }

    private void addCallSite(CallSiteLocator.Location location) {
      if (callSites.containsKey(location) || callSites.size() < MAX_CALL_SITES_PER_SHAPE) {
        callSites.merge(location, 1L, Long::sum);
      }
    }

    long executions() {
      return executions;
    }

    long statements() {
      return statements;
    }

    void addRow(int columns) {
      rows.incrementAndGet();
      values.addAndGet(columns);
    }

    long values() {
      return values.get();
    }

    long rows() {
      return rows.get();
    }

    long failures() {
      return failures;
    }

    Duration duration() {
      return Duration.ofNanos(durationNanos);
    }

    private ShapeStatistics toStatistics(SqlShape shape) {
      return new ShapeStatistics(
          shape,
          executions,
          statements,
          failures,
          inputs == null ? OptionalLong.empty() : OptionalLong.of(inputs.size()),
          duration(),
          Duration.ofNanos(longestNanos),
          callSites.entrySet().stream()
              .map(entry ->
                  new CallSite(
                      entry.getKey().className(),
                      entry.getKey().methodName(),
                      entry.getKey().lineNumber(),
                      entry.getValue()))
              .toList(),
          rows(),
          values());
    }
  }
}
