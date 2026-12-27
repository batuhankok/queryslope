package me.batuhan.queryslope.jdbc;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.ResultSet;
import java.sql.SQLException;
import me.batuhan.queryslope.core.ExecutionRecorder.InFlight;

/** Counts the rows and values that the application reads from a result. */
final class RowCountingResultSet implements InvocationHandler {

  private final ResultSet target;
  private final InFlight execution;
  private int columns;

  private RowCountingResultSet(ResultSet target, InFlight execution) {
    this.target = target;
    this.execution = execution;
  }

  static ResultSet wrap(ResultSet target, InFlight execution) {
    return (ResultSet)
        Proxy.newProxyInstance(
            RowCountingResultSet.class.getClassLoader(),
            new Class<?>[] {ResultSet.class},
            new RowCountingResultSet(target, execution));
  }

  @Override
  public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
    if (method.getName().equals("equals")) {
      return proxy == arguments[0];
    }
    Object result;
    try {
      result = method.invoke(target, arguments);
    } catch (InvocationTargetException e) {
      throw e.getCause();
    }
    if (method.getName().equals("next") && Boolean.TRUE.equals(result)) {
      execution.rowRead(columnCount());
    }
    return result;
  }

  private int columnCount() {
    if (columns == 0) {
      try {
        columns = target.getMetaData().getColumnCount();
      } catch (SQLException | RuntimeException e) {
        // The application has its row and must not fail because it cannot be described.
      }
    }
    return columns;
  }
}
