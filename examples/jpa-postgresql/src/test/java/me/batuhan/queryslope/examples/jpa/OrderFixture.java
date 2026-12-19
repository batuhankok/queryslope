package me.batuhan.queryslope.examples.jpa;

import java.util.Set;
import org.springframework.boot.test.context.TestComponent;

/** Creates the same orders on every run, each with its own customer and two titles. */
@TestComponent
class OrderFixture {

  private final CustomerRepository customers;
  private final OrderRepository orders;

  OrderFixture(CustomerRepository customers, OrderRepository orders) {
    this.customers = customers;
    this.orders = orders;
  }

  void createOrders(int count) {
    for (int i = 0; i < count; i++) {
      createOrder(String.format("B-%05d", i));
    }
  }

  Order createOrder(String reference) {
    Customer customer = customers.save(new Customer("Customer of " + reference));
    Set<String> titles = Set.of("Volume 1 of " + reference, "Volume 2 of " + reference);
    return orders.save(new Order(reference, customer, titles));
  }
}
