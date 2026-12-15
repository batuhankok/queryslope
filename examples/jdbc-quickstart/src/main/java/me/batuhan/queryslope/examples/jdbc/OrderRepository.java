package me.batuhan.queryslope.examples.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;

/** Reads orders with the name of their customer in two ways that return the same rows. */
final class OrderRepository {

  record OrderSummary(long orderId, String customerName) {}

  private final DataSource dataSource;

  OrderRepository(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  List<OrderSummary> findAllWithLookupPerOrder() throws SQLException {
    List<OrderSummary> summaries = new ArrayList<>();
    try (Connection connection = dataSource.getConnection();
        PreparedStatement orders =
            connection.prepareStatement("select id, customer_id from orders order by id");
        PreparedStatement customer =
            connection.prepareStatement("select name from customers where id = ?");
        ResultSet rows = orders.executeQuery()) {
      while (rows.next()) {
        customer.setLong(1, rows.getLong("customer_id"));
        try (ResultSet name = customer.executeQuery()) {
          name.next();
          summaries.add(new OrderSummary(rows.getLong("id"), name.getString("name")));
        }
      }
    }
    return summaries;
  }

  List<OrderSummary> findAllWithJoin() throws SQLException {
    List<OrderSummary> summaries = new ArrayList<>();
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement =
            connection.prepareStatement(
                "select o.id, c.name from orders o"
                    + " join customers c on c.id = o.customer_id order by o.id");
        ResultSet rows = statement.executeQuery()) {
      while (rows.next()) {
        summaries.add(new OrderSummary(rows.getLong("id"), rows.getString("name")));
      }
    }
    return summaries;
  }
}
