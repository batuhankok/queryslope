package me.batuhan.queryslope.server;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.batuhan.queryslope.analysis.QueryFinding;
import me.batuhan.queryslope.analysis.QueryFinding.Type;
import me.batuhan.queryslope.core.CallSite;
import me.batuhan.queryslope.core.ExecutionFailure;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.QueryExecution;
import me.batuhan.queryslope.core.ShapeStatistics;
import me.batuhan.queryslope.core.SqlShape;
import me.batuhan.queryslope.server.RequestHistory.Entry;

/** Describes requests for the browser interface. */
final class RequestJson {

  private RequestJson() {}

  static Map<String, Object> list(RequestHistory history) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("instance", history.instance());
    map.put("version", history.version());
    map.put("requests", history.entries().stream().map(RequestJson::summary).toList());
    return map;
  }

  static Map<String, Object> summary(Entry entry) {
    RecordedRequest request = entry.request();
    Measurement measurement = request.measurement();
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", entry.id());
    map.put("startedAt", request.startedAt().toString());
    map.put("method", request.method());
    request.route().ifPresent(value -> map.put("route", value));
    request.status().ifPresent(value -> map.put("status", value));
    map.put("asynchronous", request.asynchronous());
    request.failureType().ifPresent(value -> map.put("failureType", value));
    map.put("elapsedMicros", micros(measurement.elapsed()));
    map.put("executions", measurement.executionCount());
    map.put("statements", measurement.statementCount());
    map.put("failedExecutions", measurement.failedExecutionCount());
    map.put("executionMicros", micros(measurement.executionTime()));
    map.put("instrumented", measurement.isInstrumentationPresent());
    map.put("complete", measurement.isComplete());
    map.put("truncated", measurement.isTruncated());
    map.put("nPlusOne", entry.findings().count(Type.SUSPECTED_N_PLUS_ONE));
    map.put("slow", entry.findings().count(Type.SLOW_QUERY));
    map.put(
        "repeated",
        entry.findings().count(Type.REPEATED_IDENTICAL_QUERY)
            + entry.findings().count(Type.REPEATED_QUERY));
    return map;
  }

  static Map<String, Object> details(Entry entry, Duration slowQueryThreshold) {
    Measurement measurement = entry.request().measurement();
    Map<String, Object> map = summary(entry);
    map.put("slowQueryMicros", micros(slowQueryThreshold));
    map.put("unattributedExecutions", measurement.unattributedExecutionCount());
    map.put("droppedExecutions", measurement.droppedExecutionDetailCount());
    map.put("databases", List.copyOf(measurement.databaseProducts()));
    Map<SqlShape, Integer> indexes = new HashMap<>();
    List<Object> statements = new ArrayList<>();
    for (ShapeStatistics statistics : measurement.shapes()) {
      indexes.put(statistics.shape(), statements.size());
      statements.add(statement(statistics, entry.findings().all()));
    }
    map.put("shapes", statements);
    map.put(
        "timeline",
        measurement.executions().stream().map(value -> execution(value, indexes)).toList());
    return map;
  }

  private static Map<String, Object> statement(
      ShapeStatistics statistics, List<QueryFinding> findings) {
    SqlShape shape = statistics.shape();
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("category", shape.category().name());
    shape.fingerprint().ifPresent(value -> map.put("fingerprint", value));
    shape.text().ifPresent(value -> map.put("text", value));
    map.put("executions", statistics.executions());
    map.put("statements", statistics.statements());
    map.put("failedExecutions", statistics.failedExecutions());
    statistics.distinctInputs().ifPresent(value -> map.put("distinctInputs", value));
    map.put("totalMicros", micros(statistics.executionTime()));
    map.put("longestMicros", micros(statistics.longestExecution()));
    map.put("callSites", statistics.callSites().stream().map(CallSite::toString).toList());
    map.put(
        "findings",
        findings.stream()
            .filter(finding -> finding.statistics() == statistics)
            .map(finding ->
                Map.of("type", finding.type().name(), "explanation", finding.explanation()))
            .toList());
    return map;
  }

  private static Map<String, Object> execution(
      QueryExecution execution, Map<SqlShape, Integer> indexes) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("startMicros", micros(execution.startOffset()));
    map.put("durationMicros", micros(execution.duration()));
    map.put("shapes", execution.shapes().stream().map(indexes::get).toList());
    map.put("statements", execution.statements());
    map.put("batch", execution.batch());
    execution.failure().ifPresent(failure -> map.put("failure", describe(failure)));
    return map;
  }

  private static String describe(ExecutionFailure failure) {
    return failure.exceptionType()
        + failure.sqlState().map(state -> " (SQLSTATE " + state + ")").orElse("");
  }

  private static long micros(Duration duration) {
    return duration.toNanos() / 1_000;
  }
}
