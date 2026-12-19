package me.batuhan.queryslope.examples.jpa;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads orders in three ways whose number of queries grows differently. */
@Service
@Transactional(readOnly = true)
class OrderService {

  record OrderSummary(String reference, String customer) {}

  private final OrderRepository orders;

  OrderService(OrderRepository orders) {
    this.orders = orders;
  }

  /** Loads the orders and their customers with one query. */
  List<OrderSummary> list() {
    return orders.findAllWithCustomer().stream().map(OrderService::summarize).toList();
  }

  /** Loads the customer of each order with a separate query. */
  List<OrderSummary> listLazily() {
    return orders.findAllOrdered().stream().map(OrderService::summarize).toList();
  }

  /** Loads the titles of up to 25 orders with one query. */
  long countTitles() {
    return orders.findAllOrdered().stream().mapToLong(order -> order.getTitles().size()).sum();
  }

  @Transactional
  void ship(Long id) {
    orders.findById(id).orElseThrow().ship();
  }

  private static OrderSummary summarize(Order order) {
    return new OrderSummary(order.getReference(), order.getCustomer().getName());
  }
}
