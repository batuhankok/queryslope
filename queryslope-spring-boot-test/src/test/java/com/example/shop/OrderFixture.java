package com.example.shop;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Creates the same orders on every run. */
@Component
@Transactional
class OrderFixture {

  private final CustomerRepository customers;
  private final OrderRepository orders;

  OrderFixture(CustomerRepository customers, OrderRepository orders) {
    this.customers = customers;
    this.orders = orders;
  }

  void createOrders(int count) {
    createOrders(count, count);
  }

  /** Distributes the orders evenly among the customers. */
  void createOrders(int count, int customerCount) {
    List<Customer> created = new ArrayList<>();
    for (int i = 0; i < customerCount; i++) {
      created.add(new Customer("Customer " + i));
    }
    customers.saveAll(created);
    for (int i = 0; i < count; i++) {
      orders.save(new Order(String.format("ORDER-%05d", i), created.get(i % customerCount)));
    }
  }

  void deleteAll() {
    orders.deleteAllInBatch();
    customers.deleteAllInBatch();
  }
}
