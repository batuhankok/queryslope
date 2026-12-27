package me.batuhan.queryslope.jdbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.zaxxer.hikari.HikariDataSource;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.BatchUpdateException;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import me.batuhan.queryslope.core.Attempt;
import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.core.ExecutionFailure;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.core.ShapeStatistics;
import me.batuhan.queryslope.core.StatementCategory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class QuerySlopeDataSourceTest {

  private static final String SECRET = "s3cr3tvalue";

  private Connection keepAlive;
  private JdbcDataSource h2;
  private DataSource dataSource;

  @BeforeEach
  void createDatabase() throws SQLException {
    h2 = new JdbcDataSource();
    h2.setURL("jdbc:h2:mem:" + UUID.randomUUID());
    keepAlive = h2.getConnection();
    dataSource = QuerySlopeDataSource.wrap(h2);
    execute("create table customer (id int primary key, name varchar(100) not null)");
    execute("insert into customer values (1, 'Ada'), (2, 'Grace')");
  }

  @AfterEach
  void dropDatabase() throws SQLException {
    keepAlive.close();
  }

  private void execute(String sql) throws SQLException {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private String findName(int id) throws SQLException {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement =
            connection.prepareStatement("select name from customer where id = ?")) {
      statement.setInt(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        return rows.next() ? rows.getString(1) : null;
      }
    }
  }

  private long countCustomers() throws SQLException {
    try (Statement statement = keepAlive.createStatement();
        ResultSet rows = statement.executeQuery("select count(*) from customer")) {
      rows.next();
      return rows.getLong(1);
    }
  }

  @Test
  void shouldMeasureSelects() throws SQLException {
    Captured<String> captured = QuerySlope.capture(() -> findName(1) + findName(2));

    assertThat(captured.value()).isEqualTo("AdaGrace");
    assertThat(captured.measurement().executionCount()).isEqualTo(2);
    assertThat(captured.measurement().executionCount(StatementCategory.SELECT)).isEqualTo(2);
    assertThat(captured.measurement().shapes())
        .singleElement()
        .satisfies(shape -> {
          assertThat(shape.shape().text()).contains("select name from customer where id = ?");
          assertThat(shape.executions()).isEqualTo(2);
        });
    assertThat(captured.measurement().isComplete()).isTrue();
  }

  @Test
  void shouldTellIdenticalAndDifferentParametersApart() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          findName(1);
          findName(2);
          findName(2);
        });

    assertThat(measurement.isInstrumentationPresent()).isTrue();
    assertThat(measurement.databaseProducts()).containsExactly("H2");
    assertThat(measurement.shapes())
        .singleElement()
        .extracting(ShapeStatistics::distinctInputs)
        .isEqualTo(OptionalLong.of(2));
  }

  @Test
  void shouldExcludeFixtureStatementsFromMeasuredWrites() throws SQLException {
    execute("insert into customer values (10, 'Setup')");

    Measurement measurement =
        QuerySlope.measure(() -> {
          execute("insert into customer values (11, 'New')");
          execute("update customer set name = 'Other' where id = 11");
          execute("delete from customer where id = 11");
        });
    execute("delete from customer where id = 10");

    assertThat(measurement.executionCount()).isEqualTo(3);
    assertThat(measurement.executionCount(StatementCategory.INSERT)).isEqualTo(1);
    assertThat(measurement.executionCount(StatementCategory.UPDATE)).isEqualTo(1);
    assertThat(measurement.executionCount(StatementCategory.DELETE)).isEqualTo(1);
  }

  @Test
  void shouldCountAPreparedBatchAsOneExecution() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          try (Connection connection = dataSource.getConnection();
              PreparedStatement statement =
                  connection.prepareStatement("insert into customer values (?, ?)")) {
            for (int id = 100; id < 125; id++) {
              statement.setInt(1, id);
              statement.setString(2, "Customer");
              statement.addBatch();
            }
            assertThat(statement.executeBatch()).hasSize(25);
          }
        });

    assertThat(countCustomers()).isEqualTo(27);
    assertThat(measurement.executionCount()).isEqualTo(1);
    assertThat(measurement.batchExecutionCount()).isEqualTo(1);
    assertThat(measurement.batchEntryCount()).isEqualTo(25);
    assertThat(measurement.statementCount(StatementCategory.INSERT)).isEqualTo(25);
  }

  @Test
  void shouldSeparateTheShapesOfAStatementBatch() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          try (Connection connection = dataSource.getConnection();
              Statement statement = connection.createStatement()) {
            statement.addBatch("insert into customer values (3, 'A')");
            statement.addBatch("insert into customer values (4, 'B')");
            statement.addBatch("delete from customer where id = 3");
            statement.executeBatch();
          }
        });

    assertThat(measurement.executionCount()).isEqualTo(1);
    assertThat(measurement.statementCount()).isEqualTo(3);
    assertThat(measurement.statementCount(StatementCategory.INSERT)).isEqualTo(2);
    assertThat(measurement.statementCount(StatementCategory.DELETE)).isEqualTo(1);
    assertThat(measurement.shapes()).hasSize(2);
  }

  @Test
  void shouldIgnoreAClearedBatch() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          try (Connection connection = dataSource.getConnection();
              Statement statement = connection.createStatement()) {
            statement.addBatch("delete from customer");
            statement.clearBatch();
            statement.addBatch("insert into customer values (3, 'A')");
            statement.executeBatch();
          }
        });

    assertThat(measurement.statementCount()).isEqualTo(1);
    assertThat(measurement.executionCount(StatementCategory.DELETE)).isZero();
  }

  @Test
  void shouldMeasureCallsAndLargeUpdates() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          try (Connection connection = dataSource.getConnection();
              CallableStatement call = connection.prepareCall("{call abs(?)}");
              Statement statement = connection.createStatement()) {
            call.setInt(1, -5);
            call.execute();
            statement.executeLargeUpdate("update customer set name = 'X'");
          }
        });

    assertThat(measurement.executionCount(StatementCategory.CALL)).isEqualTo(1);
    assertThat(measurement.executionCount(StatementCategory.UPDATE)).isEqualTo(1);
  }

  @Test
  void shouldRecordFailedExecutions() {
    Attempt<Object> attempt =
        QuerySlope.attempt(() -> {
          execute("insert into customer values (1, '" + SECRET + "')");
          return null;
        });

    assertThat(attempt.failure()).get().isInstanceOf(SQLException.class);
    Measurement measurement = attempt.measurement();
    assertThat(measurement.executionCount(StatementCategory.INSERT)).isEqualTo(1);
    assertThat(measurement.failedExecutionCount()).isEqualTo(1);
    ExecutionFailure failure = measurement.executions().get(0).failure().orElseThrow();
    assertThat(failure.sqlState()).contains("23505");
    assertThat(failure.toString()).doesNotContain(SECRET);
  }

  @Test
  void shouldRecordFailedBatches() {
    Attempt<Object> attempt =
        QuerySlope.attempt(() -> {
          try (Connection connection = dataSource.getConnection();
              Statement statement = connection.createStatement()) {
            statement.addBatch("insert into customer values (5, 'A')");
            statement.addBatch("insert into customer values (1, 'Duplicate')");
            return statement.executeBatch();
          }
        });

    assertThat(attempt.failure()).get().isInstanceOf(BatchUpdateException.class);
    assertThat(attempt.measurement().failedExecutionCount()).isEqualTo(1);
    assertThat(attempt.measurement().batchEntryCount()).isEqualTo(2);
  }

  @Test
  void shouldMeasureNestedCaptures() throws SQLException {
    List<Measurement> inner = new ArrayList<>();

    Measurement outer =
        QuerySlope.measure(() -> {
          findName(1);
          inner.add(QuerySlope.measure(() -> execute("delete from customer where id = 2")));
          findName(1);
        });

    assertThat(inner.get(0).executionCount()).isEqualTo(1);
    assertThat(inner.get(0).executionCount(StatementCategory.SELECT)).isZero();
    assertThat(outer.executionCount()).isEqualTo(3);
    assertThat(outer.executionCount(StatementCategory.DELETE)).isEqualTo(1);
  }

  @Test
  void shouldIsolateThreadsThatShareADataSource() throws Exception {
    int threads = 4;
    CyclicBarrier barrier = new CyclicBarrier(threads);
    ExecutorService executor = Executors.newFixedThreadPool(threads);
    try {
      List<Future<Measurement>> results = new ArrayList<>();
      for (int i = 1; i <= threads; i++) {
        int repetitions = i * 5;
        results.add(
            executor.submit(() ->
                QuerySlope.measure(() -> {
                  barrier.await(10, TimeUnit.SECONDS);
                  for (int n = 0; n < repetitions; n++) {
                    findName(1);
                  }
                  barrier.await(10, TimeUnit.SECONDS);
                })));
      }
      for (int i = 1; i <= threads; i++) {
        Measurement measurement = results.get(i - 1).get(20, TimeUnit.SECONDS);
        assertThat(measurement.executionCount()).isEqualTo(i * 5L);
        assertThat(measurement.isComplete()).isTrue();
      }
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void shouldMarkAsynchronousQueriesAsIncomplete() throws Exception {
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Measurement measurement =
          QuerySlope.measure(() -> executor.submit(() -> findName(1)).get(10, TimeUnit.SECONDS));

      assertThat(measurement.executionCount()).isZero();
      assertThat(measurement.unattributedExecutionCount()).isEqualTo(1);
      assertThat(measurement.isComplete()).isFalse();
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void shouldStopRecordingAfterAFailure() throws SQLException {
    assertThatThrownBy(() ->
            QuerySlope.measure(() -> {
              findName(1);
              throw new IllegalStateException("boom");
            }))
        .isExactlyInstanceOf(IllegalStateException.class);

    findName(1);
    assertThat(QuerySlope.measure(() -> findName(2)).executionCount()).isEqualTo(1);
  }

  @Test
  void shouldNotExposeValues() throws Exception {
    PrintStream originalOut = System.out;
    PrintStream originalErr = System.err;
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    Measurement measurement;
    try (PrintStream captured = new PrintStream(output, true, StandardCharsets.UTF_8)) {
      System.setOut(captured);
      System.setErr(captured);
      measurement =
          QuerySlope.measure(() -> {
            execute("update customer set name = '" + SECRET + "' where id = 1 -- " + SECRET);
            execute("create user app password '" + SECRET + "'");
            try (Connection connection = dataSource.getConnection();
                PreparedStatement statement =
                    connection.prepareStatement("insert into customer values (?, ?)")) {
              statement.setInt(1, 7);
              statement.setString(2, SECRET);
              statement.executeUpdate();
              assertThat(catchThrowable(statement::executeUpdate)).isInstanceOf(SQLException.class);
            }
          });
    } finally {
      System.setOut(originalOut);
      System.setErr(originalErr);
    }

    assertThat(output.toString(StandardCharsets.UTF_8)).isEmpty();
    assertThat(measurement.executionCount()).isEqualTo(4);
    assertThat(measurement.toString()).doesNotContain(SECRET);
    assertThat(measurement.executions().toString()).doesNotContain(SECRET);
    assertThat(measurement.shapes().toString())
        .doesNotContain(SECRET)
        .contains("update customer set name = ?");
  }

  @Test
  void shouldKeepQuotedIdentifiersOfKnownDatabases() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> execute("select \"NAME\" from \"CUSTOMER\""));

    assertThat(measurement.shapes().get(0).shape().text())
        .contains("select \"NAME\" from \"CUSTOMER\"");
  }

  @Test
  void shouldPreserveTransactions() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          try (Connection connection = dataSource.getConnection();
              Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.executeUpdate("delete from customer");
            assertThat(statement.getConnection()).isSameAs(connection);
            connection.rollback();
          }
        });

    assertThat(countCustomers()).isEqualTo(2);
    assertThat(measurement.executionCount()).isEqualTo(1);
  }

  @Test
  void shouldPreservePoolingUnwrappingAndClosing() throws Exception {
    HikariDataSource pool = new HikariDataSource();
    pool.setDataSource(h2);
    pool.setMaximumPoolSize(1);
    pool.setConnectionTimeout(1_000);
    DataSource observed = QuerySlopeDataSource.wrap(pool);

    Measurement measurement =
        QuerySlope.measure(() -> {
          for (int i = 0; i < 3; i++) {
            try (Connection connection = observed.getConnection();
                Statement statement = connection.createStatement()) {
              statement.executeQuery("select 1").close();
              assertThat(connection.isWrapperFor(org.h2.jdbc.JdbcConnection.class)).isTrue();
              assertThat(connection.unwrap(org.h2.jdbc.JdbcConnection.class)).isNotNull();
              assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isEqualTo(1);
            }
            assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
          }
        });

    assertThat(measurement.executionCount()).isEqualTo(3);
    assertThat(observed.unwrap(HikariDataSource.class)).isSameAs(pool);
    assertThat(observed.isWrapperFor(HikariDataSource.class)).isTrue();
    ((AutoCloseable) observed).close();
    assertThat(pool.isClosed()).isTrue();
  }

  @Test
  void shouldReturnAnInstrumentedDataSourceUnchanged() throws SQLException {
    assertThat(QuerySlopeDataSource.isInstrumented(h2)).isFalse();
    assertThat(QuerySlopeDataSource.wrap(dataSource)).isSameAs(dataSource);

    try (HikariDataSource pool = new HikariDataSource()) {
      pool.setDataSource(dataSource);
      pool.getConnection().close();
      assertThat(QuerySlopeDataSource.wrap(pool)).isSameAs(pool);
    }
  }

  @Test
  void shouldCountOnceWhenWrappingAnUnstartedPoolOfInstrumentedConnections() throws SQLException {
    try (HikariDataSource pool = new HikariDataSource()) {
      pool.setDataSource(dataSource);
      DataSource observed = QuerySlopeDataSource.wrap(pool);
      assertThat(observed).isNotSameAs(pool);

      Measurement measurement =
          QuerySlope.measure(() -> {
            try (Connection connection = observed.getConnection();
                Statement statement = connection.createStatement()) {
              statement.execute("select count(*) from customer");
            }
          });

      assertThat(measurement.executionCount()).isEqualTo(1);
    }
  }

  @Test
  void shouldNotExposeTheConnectionString() {
    assertThat(dataSource.toString())
        .isEqualTo("QuerySlopeDataSource[org.h2.jdbcx.JdbcDataSource]");
  }

  @Test
  void shouldRethrowTheExactConnectionException() {
    SQLException checked = new SQLException("checked");
    IllegalStateException unchecked = new IllegalStateException("unchecked");

    assertThatThrownBy(() -> QuerySlopeDataSource.wrap(failingDataSource(checked)).getConnection())
        .isSameAs(checked);
    assertThatThrownBy(
            () -> QuerySlopeDataSource.wrap(failingDataSource(unchecked)).getConnection())
        .isSameAs(unchecked);
    assertThat(QuerySlopeDataSource.isInstrumented(failingDataSource(checked))).isFalse();
  }

  @Test
  void shouldRethrowTheExactStatementException() throws SQLException {
    for (Throwable original :
        List.of(new SQLException("checked"), new IllegalStateException("unchecked"))) {
      Statement statement = stub(Statement.class, original, null);
      Connection connection = stub(Connection.class, null, statement);
      DataSource source = QuerySlopeDataSource.wrap(stub(DataSource.class, null, connection));

      Attempt<Boolean> attempt =
          QuerySlope.attempt(
              () -> source.getConnection().createStatement().execute("select \"a\""));

      assertThat(attempt.failure()).containsSame(original);
      assertThat(attempt.measurement().failedExecutionCount()).isEqualTo(1);
      assertThat(attempt.measurement().shapes().get(0).shape().text())
          .as("unknown syntax stays conservative")
          .isEmpty();
    }
  }

  private static DataSource failingDataSource(Throwable failure) {
    return stub(DataSource.class, failure, null);
  }

  /** Every call fails with the given exception or returns the given result if its type fits. */
  private static <T> T stub(Class<T> type, Throwable failure, Object result) {
    return type.cast(
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (self, method, args) -> {
              if (failure != null) {
                throw failure;
              }
              if (method.getReturnType() == boolean.class) {
                return false;
              }
              return method.getReturnType().isInstance(result) ? result : null;
            }));
  }

  private static int readAll(ResultSet rows) throws SQLException {
    int count = 0;
    while (rows.next()) {
      count++;
    }
    return count;
  }

  @Test
  void shouldCountTheRowsThatAreRead() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          try (Connection connection = dataSource.getConnection();
              Statement statement = connection.createStatement()) {
            assertThat(readAll(statement.executeQuery("select id, name from customer")))
                .isEqualTo(2);
            assertThat(statement.executeQuery("select name from customer").next()).isTrue();
            statement.executeQuery("select id from customer");
          }
        });

    assertThat(measurement.rowCount()).isEqualTo(3);
    assertThat(measurement.valueCount()).isEqualTo(5);
    assertThat(measurement.shapes())
        .extracting(ShapeStatistics::values)
        .containsExactly(4L, 1L, 0L);
    assertThat(measurement.shapes()).extracting(ShapeStatistics::rows).containsExactly(2L, 1L, 0L);
  }

  @Test
  void shouldAttributeResultsThatAreRequestedLater() throws SQLException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          try (Connection connection = dataSource.getConnection();
              Statement customers = connection.createStatement();
              Statement names = connection.createStatement()) {
            customers.execute("select id, name from customer");
            names.execute("select name from customer where id = 1");
            readAll(customers.getResultSet());
            readAll(names.getResultSet());
          }
        });

    assertThat(measurement.shapes()).extracting(ShapeStatistics::rows).containsExactly(2L, 1L);
  }

  @Test
  void shouldCountRowsOnlyWhileTheMeasurementIsOpen() throws SQLException {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      ResultSet[] rows = new ResultSet[1];
      Measurement[] inner = new Measurement[1];
      Measurement outer =
          QuerySlope.measure(() -> {
            inner[0] =
                QuerySlope.measure(() -> {
                  rows[0] = statement.executeQuery("select id from customer");
                  rows[0].next();
                });
            rows[0].next();
          });
      rows[0].next();

      assertThat(inner[0].rowCount()).isEqualTo(1);
      assertThat(outer.rowCount()).isEqualTo(2);
    }
  }

  @Test
  void shouldNotWrapResultsOutsideAMeasurement() throws SQLException {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select id from customer")) {
      QuerySlope.measure(() -> {
        statement.execute();
      });
      statement.execute();

      assertThat(Proxy.isProxyClass(statement.getResultSet().getClass())).isFalse();
      assertThat(Proxy.isProxyClass(statement.executeQuery().getClass())).isFalse();
    }
  }

  @Test
  void shouldKeepTheBehaviorOfMeasuredResults() throws SQLException {
    QuerySlope.measure(() -> {
      try (Connection connection = dataSource.getConnection();
          Statement statement = connection.createStatement();
          ResultSet rows = statement.executeQuery("select id from customer")) {
        assertThat(rows).isEqualTo(rows).hasSameHashCodeAs(rows);
        assertThat(rows.isWrapperFor(org.h2.jdbc.JdbcResultSet.class)).isTrue();
        assertThat(rows.unwrap(org.h2.jdbc.JdbcResultSet.class)).isNotNull();
        assertThatThrownBy(() -> rows.getString("missing")).isInstanceOf(SQLException.class);
      }
    });
  }
}
