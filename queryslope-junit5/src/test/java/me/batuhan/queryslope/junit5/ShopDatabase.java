package me.batuhan.queryslope.junit5;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import javax.sql.DataSource;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import org.h2.jdbcx.JdbcDataSource;

/** A private in-memory database, so that tests can run in parallel. */
final class ShopDatabase {

  private final DataSource dataSource;

  ShopDatabase() {
    JdbcDataSource h2 = new JdbcDataSource();
    h2.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    dataSource = QuerySlopeDataSource.wrap(h2);
    execute("create table customers (id int primary key, name varchar(100))");
  }

  void execute(String sql) {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void insertCustomers(int count) {
    for (int id = 0; id < count; id++) {
      execute("insert into customers values (" + id + ", 'Customer " + id + "')");
    }
  }

  void findEachCustomer(int count) {
    for (int id = 0; id < count; id++) {
      try (Connection connection = dataSource.getConnection();
          PreparedStatement statement =
              connection.prepareStatement("select name from customers where id = ?")) {
        statement.setInt(1, id);
        statement.executeQuery();
      } catch (SQLException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  int countRows(String query) {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet rows = statement.executeQuery(query)) {
      int count = 0;
      while (rows.next()) {
        count++;
      }
      return count;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  int countCustomers() {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet rows = statement.executeQuery("select count(*) from customers")) {
      rows.next();
      return rows.getInt(1);
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }
}
