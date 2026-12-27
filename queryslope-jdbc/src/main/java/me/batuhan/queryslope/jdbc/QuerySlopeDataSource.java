package me.batuhan.queryslope.jdbc;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.Objects;
import java.util.logging.Logger;
import javax.sql.DataSource;
import me.batuhan.queryslope.core.ExecutionRecorder;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.proxy.SimpleResultSetProxyLogicFactory;

/**
 * A data source whose statements are visible to {@link me.batuhan.queryslope.core.QuerySlope}
 * captures.
 *
 * <p>Wrap the outermost data source, for example the connection pool. Everything else behaves like
 * the original: transactions, pooling, exceptions, {@code unwrap} and {@code close} are delegated
 * unchanged. Without an open capture, executions are neither inspected nor stored. Results of
 * measured executions are wrapped to count their rows, so use {@code unwrap} instead of a cast to
 * reach a driver class.
 *
 * <p>Intended for tests and local analysis. Statements reached by unwrapping a connection or
 * statement, or through {@link java.sql.ResultSet#getStatement()} and {@link
 * java.sql.DatabaseMetaData#getConnection()}, belong to the driver and bypass the instrumentation.
 *
 * @since 1.0.0
 */
@SuppressWarnings("try") // close() passes on whatever the original declares
public final class QuerySlopeDataSource implements DataSource, AutoCloseable {

  private final DataSource target;

  private QuerySlopeDataSource(DataSource target) {
    this.target = target;
    ExecutionRecorder.registerInstrumentation();
  }

  /**
   * Instruments a data source. A data source that is already known to be instrumented is returned
   * unchanged. Wrapping a pool whose connections are instrumented does not count executions twice
   * either.
   */
  public static DataSource wrap(DataSource dataSource) {
    Objects.requireNonNull(dataSource, "dataSource");
    return isInstrumented(dataSource) ? dataSource : new QuerySlopeDataSource(dataSource);
  }

  /**
   * Tells whether a data source is known to be instrumented, directly or behind wrappers.
   *
   * <p>A {@code false} result is not conclusive. Some wrappers do not support {@link
   * #isWrapperFor}, and HikariCP does not answer it before the pool has started.
   */
  public static boolean isInstrumented(DataSource dataSource) {
    if (dataSource instanceof QuerySlopeDataSource) {
      return true;
    }
    try {
      return dataSource.isWrapperFor(QuerySlopeDataSource.class);
    } catch (SQLException | RuntimeException | AbstractMethodError e) {
      // Older data sources reject this call instead of answering it.
      return false;
    }
  }

  @Override
  public Connection getConnection() throws SQLException {
    return observe(target.getConnection());
  }

  @Override
  public Connection getConnection(String username, String password) throws SQLException {
    return observe(target.getConnection(username, password));
  }

  private static Connection observe(Connection connection) {
    if (connection == null || isObserved(connection)) {
      return connection;
    }
    ConnectionInfo info = new ConnectionInfo();
    info.setConnectionId("");
    info.setDataSourceName("");
    // One listener per connection, because a routing data source may reach different databases.
    RecordingListener listener = new RecordingListener();
    ProxyConfig config =
        ProxyConfig.Builder.create()
            .queryListener(listener)
            .jdbcProxyFactory(new RecordingProxyFactory(listener))
            // Required to have results passed to the factory, which does not use this one.
            .resultSetProxyLogicFactory(new SimpleResultSetProxyLogicFactory())
            .build();
    return config.getJdbcProxyFactory().createConnection(connection, info, config);
  }

  /** Finds instrumentation that {@link #isInstrumented} missed because a pool had not started. */
  private static boolean isObserved(Connection connection) {
    try {
      if (!connection.isWrapperFor(ProxyJdbcObject.class)) {
        return false;
      }
      return connection
          .unwrap(ProxyJdbcObject.class)
          .getProxyConfig()
          .getQueryListener()
          .getListeners()
          .stream()
          .anyMatch(RecordingListener.class::isInstance);
    } catch (SQLException | RuntimeException | AbstractMethodError e) {
      return false;
    }
  }

  @Override
  public PrintWriter getLogWriter() throws SQLException {
    return target.getLogWriter();
  }

  @Override
  public void setLogWriter(PrintWriter out) throws SQLException {
    target.setLogWriter(out);
  }

  @Override
  public int getLoginTimeout() throws SQLException {
    return target.getLoginTimeout();
  }

  @Override
  public void setLoginTimeout(int seconds) throws SQLException {
    target.setLoginTimeout(seconds);
  }

  @Override
  public Logger getParentLogger() throws SQLFeatureNotSupportedException {
    return target.getParentLogger();
  }

  @Override
  public <T> T unwrap(Class<T> type) throws SQLException {
    if (type.isInstance(this)) {
      return type.cast(this);
    }
    return type.isInstance(target) ? type.cast(target) : target.unwrap(type);
  }

  @Override
  public boolean isWrapperFor(Class<?> type) throws SQLException {
    return type.isInstance(this) || type.isInstance(target) || target.isWrapperFor(type);
  }

  /** Closes the original data source if it is {@link AutoCloseable}. */
  @Override
  public void close() throws Exception {
    if (target instanceof AutoCloseable closeable) {
      closeable.close();
    }
  }

  @Override
  public String toString() {
    // The description of the original may contain a connection string.
    return "QuerySlopeDataSource[" + target.getClass().getName() + "]";
  }
}
