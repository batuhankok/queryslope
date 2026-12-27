package me.batuhan.queryslope.benchmarks;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import me.batuhan.queryslope.core.CaptureOptions;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Loads 100 customers by their primary key, one query each, and reports the time of one query. This
 * is the pattern of an N+1 problem, and with H2 the query itself takes little time, so that the
 * overhead becomes visible. Other benchmarks read 10,000 orders with one query and report the time
 * of one row.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@OperationsPerInvocation(RecordingOverhead.QUERIES)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(3)
public class RecordingOverhead {

  static final int QUERIES = 100;
  static final int ROWS = 10_000;

  private static final CaptureOptions WITH_CALL_SITES =
      CaptureOptions.DEFAULT.withCallSitesIn("me.batuhan.queryslope.benchmarks");

  @Param({"h2", "postgresql"})
  private String database;

  private PostgreSQLContainer container;
  private HikariDataSource plain;
  private DataSource wrapped;

  @Setup
  public void createDatabase() throws SQLException {
    HikariConfig config = new HikariConfig();
    if (database.equals("postgresql")) {
      container = new PostgreSQLContainer("postgres:17-alpine");
      container.start();
      config.setJdbcUrl(container.getJdbcUrl());
      config.setUsername(container.getUsername());
      config.setPassword(container.getPassword());
    } else {
      config.setJdbcUrl("jdbc:h2:mem:benchmark");
    }
    config.setMaximumPoolSize(1);
    plain = new HikariDataSource(config);
    wrapped = QuerySlopeDataSource.wrap(plain);
    try (Connection connection = plain.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute("create table customers (id bigint primary key, name varchar(100))");
      for (int id = 0; id < QUERIES; id++) {
        statement.execute("insert into customers values (" + id + ", 'Customer " + id + "')");
      }
      statement.execute("create table orders (id bigint primary key, reference varchar(100))");
      statement.execute(
          "insert into orders select n, 'Order ' || n from "
              + (database.equals("h2") ? "system_range" : "generate_series")
              + "(1, "
              + ROWS
              + ") as s(n)");
    }
  }

  @TearDown
  public void closeDatabase() {
    plain.close();
    if (container != null) {
      container.stop();
    }
  }

  @Benchmark
  public int withoutQuerySlope() throws SQLException {
    return loadCustomers(plain);
  }

  @Benchmark
  public int wrappedWithoutMeasurement() throws SQLException {
    return loadCustomers(wrapped);
  }

  @Benchmark
  public Object measured() throws SQLException {
    return QuerySlope.capture(() -> loadCustomers(wrapped));
  }

  @Benchmark
  public Object measuredWithCallSites() throws SQLException {
    return QuerySlope.capture(WITH_CALL_SITES, () -> loadCustomers(wrapped));
  }

  @Benchmark
  @OperationsPerInvocation(ROWS)
  @OutputTimeUnit(TimeUnit.NANOSECONDS)
  public int rowsWithoutQuerySlope() throws SQLException {
    return loadOrders(plain);
  }

  @Benchmark
  @OperationsPerInvocation(ROWS)
  @OutputTimeUnit(TimeUnit.NANOSECONDS)
  public Object rowsMeasured() throws SQLException {
    return QuerySlope.capture(() -> loadOrders(wrapped));
  }

  private static int loadOrders(DataSource dataSource) throws SQLException {
    int length = 0;
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement =
            connection.prepareStatement("select id, reference from orders");
        ResultSet rows = statement.executeQuery()) {
      while (rows.next()) {
        length += rows.getString(2).length();
      }
    }
    return length;
  }

  private static int loadCustomers(DataSource dataSource) throws SQLException {
    int length = 0;
    try (Connection connection = dataSource.getConnection()) {
      for (int id = 0; id < QUERIES; id++) {
        try (PreparedStatement statement =
            connection.prepareStatement("select name from customers where id = ?")) {
          statement.setLong(1, id);
          try (ResultSet rows = statement.executeQuery()) {
            rows.next();
            length += rows.getString(1).length();
          }
        }
      }
    }
    return length;
  }
}
