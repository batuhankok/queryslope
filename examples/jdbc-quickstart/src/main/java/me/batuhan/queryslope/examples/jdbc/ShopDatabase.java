package me.batuhan.queryslope.examples.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcConnectionPool;

/** An in-memory database in which every order belongs to a different customer. */
final class ShopDatabase implements AutoCloseable {

  private final JdbcConnectionPool pool;

  ShopDatabase(int orders) throws SQLException {
    pool = JdbcConnectionPool.create("jdbc:h2:mem:shop-" + orders + ";DB_CLOSE_DELAY=-1", "sa", "");
    try (Connection connection = pool.getConnection();
        Statement schema = connection.createStatement()) {
      schema.execute("drop all objects");
      schema.execute("create table customers (id bigint primary key, name varchar(100) not null)");
      schema.execute(
          "create table orders (id bigint primary key,"
              + " customer_id bigint not null references customers)");
      try (PreparedStatement customer =
              connection.prepareStatement("insert into customers values (?, ?)");
          PreparedStatement order =
              connection.prepareStatement("insert into orders values (?, ?)")) {
        for (int id = 1; id <= orders; id++) {
          customer.setLong(1, id);
          customer.setString(2, "Customer " + id);
          customer.addBatch();
          order.setLong(1, id);
          order.setLong(2, id);
          order.addBatch();
        }
        customer.executeBatch();
        order.executeBatch();
      }
    }
  }

  DataSource dataSource() {
    return pool;
  }

  @Override
  public void close() {
    pool.dispose();
  }
}
