package me.batuhan.queryslope.server;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import javax.sql.DataSource;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import org.h2.jdbcx.JdbcDataSource;

/** Creates requests that executed real queries. */
final class Requests {

  static final String CONFIDENTIAL = "ada.lovelace@example.com";

  private Requests() {}

  static RecordedRequest withQueries(String route, int queries) throws Exception {
    DataSource dataSource = dataSource();
    try (Connection connection = dataSource.getConnection()) {
      return of(
          route,
          QuerySlope.measure(() -> {
            for (int id = 0; id < queries; id++) {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "select count(*) from orders where customer_id = ? and email <> '"
                          + CONFIDENTIAL
                          + "'")) {
                statement.setInt(1, id);
                statement.executeQuery().close();
              }
            }
          }));
    }
  }

  static RecordedRequest withDistinctStatements(String route, int statements, int length)
      throws Exception {
    try (Connection connection = dataSource().getConnection();
        Statement statement = connection.createStatement()) {
      String columns = "id, ".repeat(length / 4);
      return of(
          route,
          QuerySlope.measure(() -> {
            for (int i = 0; i < statements; i++) {
              statement
                  .executeQuery("select " + columns + "id as column_" + i + "x from orders")
                  .close();
            }
          }));
    }
  }

  private static RecordedRequest of(String route, Measurement measurement) {
    return new RecordedRequest(
        Instant.parse("2026-01-05T09:30:00Z"),
        "GET",
        Optional.of(route),
        OptionalInt.of(200),
        false,
        Optional.empty(),
        measurement);
  }

  private static DataSource dataSource() throws SQLException {
    JdbcDataSource h2 = new JdbcDataSource();
    h2.setURL("jdbc:h2:mem:requests;DB_CLOSE_DELAY=-1");
    try (Connection connection = h2.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute(
          "create table if not exists orders (id int, customer_id int, email varchar(100))");
    }
    return QuerySlopeDataSource.wrap(h2);
  }
}
