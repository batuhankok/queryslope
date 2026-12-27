package me.batuhan.queryslope.jdbc;

import java.sql.ResultSet;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.jdk.JdkJdbcProxyFactory;

/** Leaves results alone unless a capture recorded the execution they belong to. */
final class RecordingProxyFactory extends JdkJdbcProxyFactory {

  private final RecordingListener listener;

  RecordingProxyFactory(RecordingListener listener) {
    this.listener = listener;
  }

  @Override
  public ResultSet createResultSet(
      ResultSet resultSet, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
    return listener
        .executionOf(resultSet)
        .map(execution -> RowCountingResultSet.wrap(resultSet, execution))
        .orElse(resultSet);
  }
}
