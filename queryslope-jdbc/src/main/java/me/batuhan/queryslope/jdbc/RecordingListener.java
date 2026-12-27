package me.batuhan.queryslope.jdbc;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import me.batuhan.queryslope.core.ExecutedSql;
import me.batuhan.queryslope.core.ExecutionRecorder;
import me.batuhan.queryslope.core.ExecutionRecorder.InFlight;
import me.batuhan.queryslope.core.SqlSyntax;
import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;

/** Forwards the executions of one connection to the recorder. */
final class RecordingListener implements QueryExecutionListener {

  private static final String IN_FLIGHT = "queryslope.inFlight";

  /** Products whose lexical rules match {@link SqlSyntax#STANDARD}. */
  private static final Set<String> STANDARD_PRODUCTS = Set.of("H2", "PostgreSQL");

  /** The execution in progress, whose result is created before the execution finishes. */
  private static final ThreadLocal<InFlight> EXECUTING = new ThreadLocal<>();

  /** Executions whose result is requested later with {@link Statement#getResultSet()}. */
  private final Map<Statement, InFlight> executed =
      Collections.synchronizedMap(new WeakHashMap<>());

  private record Database(String product, SqlSyntax syntax) {}

  private volatile Database database;

  @Override
  public void beforeQuery(ExecutionInfo execution, List<QueryInfo> queries) {
    InFlight inFlight = ExecutionRecorder.start();
    execution.addCustomValue(IN_FLIGHT, inFlight);
    if (inFlight.isRecorded()) {
      EXECUTING.set(inFlight);
    }
  }

  @Override
  public void afterQuery(ExecutionInfo execution, List<QueryInfo> queries) {
    InFlight inFlight = execution.getCustomValue(IN_FLIGHT, InFlight.class);
    if (inFlight.isRecorded()) {
      EXECUTING.remove();
    }
    if (execution.getThrowable() == null && execution.getMethod().getName().equals("execute")) {
      if (inFlight.isRecorded()) {
        executed.put(execution.getStatement(), inFlight);
      } else if (!executed.isEmpty()) {
        executed.remove(execution.getStatement());
      }
    }
    inFlight.finish(() -> describe(execution, queries), execution.getThrowable());
  }

  /** Finds the recorded execution that a new result belongs to. */
  Optional<InFlight> executionOf(ResultSet result) {
    InFlight executing = EXECUTING.get();
    if (executing != null) {
      return Optional.of(executing);
    }
    if (executed.isEmpty()) {
      return Optional.empty();
    }
    try {
      return Optional.ofNullable(executed.get(result.getStatement()));
    } catch (SQLException | RuntimeException e) {
      return Optional.empty();
    }
  }

  private ExecutedSql describe(ExecutionInfo execution, List<QueryInfo> queries) {
    Database target = databaseOf(execution.getStatement());
    return describe(execution, queries, target.syntax()).onDatabase(target.product());
  }

  private static ExecutedSql describe(
      ExecutionInfo execution, List<QueryInfo> queries, SqlSyntax rules) {
    if (!execution.isBatch()) {
      return ExecutedSql.single(queries.get(0).getQuery(), rules, parametersOf(queries.get(0)));
    }
    return execution.getStatementType() == StatementType.STATEMENT
        ? ExecutedSql.statementBatch(queries.stream().map(QueryInfo::getQuery).toList(), rules)
        : ExecutedSql.preparedBatch(queries.get(0).getQuery(), execution.getBatchSize(), rules);
  }

  private static List<Object> parametersOf(QueryInfo query) {
    List<Object> parameters = new ArrayList<>();
    for (List<ParameterSetOperation> operations : query.getParametersList()) {
      for (ParameterSetOperation operation : operations) {
        parameters.add(operation.getMethod().getName());
        Collections.addAll(parameters, operation.getArgs());
      }
    }
    return parameters;
  }

  private Database databaseOf(Statement statement) {
    Database known = database;
    if (known != null) {
      return known;
    }
    try {
      String product = statement.getConnection().getMetaData().getDatabaseProductName();
      known =
          new Database(
              product,
              product != null && STANDARD_PRODUCTS.contains(product)
                  ? SqlSyntax.STANDARD
                  : SqlSyntax.UNKNOWN);
      database = known;
      return known;
    } catch (SQLException | RuntimeException e) {
      // The failed execution may have broken the connection. Stay conservative and ask again later.
      return new Database(null, SqlSyntax.UNKNOWN);
    }
  }
}
