package com.example.shop;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Offers the same order list through different access strategies. */
@Service
@Transactional(readOnly = true)
class OrderService {

  private final OrderRepository orders;
  private final JdbcTemplate jdbc;

  OrderService(OrderRepository orders, JdbcTemplate jdbc) {
    this.orders = orders;
    this.jdbc = jdbc;
  }

  List<OrderSummary> findAllLazily() {
    return summarize(orders.findAllByReference());
  }

  List<OrderSummary> findAllWithJoin() {
    return summarize(orders.findAllWithCustomer());
  }

  private static List<OrderSummary> summarize(List<Order> orders) {
    return orders.stream()
        .map(order -> new OrderSummary(order.getReference(), order.getCustomer().getName()))
        .toList();
  }

  List<OrderSummary> findAllWithJdbcLookups() {
    return jdbc.query(
        "select reference, customer_id from orders order by reference",
        (row, index) ->
            new OrderSummary(
                row.getString(1),
                jdbc.queryForObject(
                    "select name from customers where id = ?", String.class, row.getLong(2))));
  }

  List<OrderSummary> findAllWithJdbcJoin() {
    return jdbc.query(
        "select o.reference, c.name from orders o join customers c on c.id = o.customer_id"
            + " order by o.reference",
        (row, index) -> new OrderSummary(row.getString(1), row.getString(2)));
  }
}
