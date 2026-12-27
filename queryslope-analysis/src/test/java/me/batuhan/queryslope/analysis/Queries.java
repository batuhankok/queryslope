package me.batuhan.queryslope.analysis;

import java.util.List;
import me.batuhan.queryslope.core.ExecutedSql;
import me.batuhan.queryslope.core.ExecutionRecorder;
import me.batuhan.queryslope.core.SqlSyntax;

/** Simulates instrumented executions, so that the rules can be tested without a database. */
final class Queries {

  static final String ALL_ORDERS = "select id, customer_id from orders";
  static final String CUSTOMER_BY_ID = "select name from customers where id = ?";
  static final String CUSTOMERS_BY_IDS = "select name from customers where id in (?, ?)";

  static {
    ExecutionRecorder.registerInstrumentation();
  }

  private Queries() {}

  static void execute(String sql, Object... parameters) {
    ExecutionRecorder.start()
        .finish(() -> ExecutedSql.single(sql, SqlSyntax.STANDARD, List.of(parameters)), null);
  }

  static void executeReading(int rows, String sql) {
    ExecutionRecorder.InFlight execution = ExecutionRecorder.start();
    execution.finish(() -> ExecutedSql.single(sql, SqlSyntax.STANDARD, List.of()), null);
    for (int row = 0; row < rows; row++) {
      execution.rowRead(3);
    }
  }

  static void executeBatch(String sql, int entries) {
    ExecutionRecorder.start()
        .finish(() -> ExecutedSql.preparedBatch(sql, entries, SqlSyntax.STANDARD), null);
  }
}
