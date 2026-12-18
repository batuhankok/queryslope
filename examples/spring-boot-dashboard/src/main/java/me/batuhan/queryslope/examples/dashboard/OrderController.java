package me.batuhan.queryslope.examples.dashboard;

import java.util.List;
import java.util.concurrent.Callable;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/orders")
@Transactional(readOnly = true)
class OrderController {

  private final OrderRepository orders;

  OrderController(OrderRepository orders) {
    this.orders = orders;
  }

  /** Executes one query for the orders and another one for each customer. */
  @GetMapping
  List<OrderSummary> list() {
    return orders.findAllOrdered().stream().map(OrderSummary::of).toList();
  }

  /** Returns the same orders with a single query. */
  @GetMapping("/joined")
  List<OrderSummary> listJoined() {
    return orders.findAllWithCustomer().stream().map(OrderSummary::of).toList();
  }

  @GetMapping("/{id}")
  OrderSummary show(@PathVariable Long id) {
    return orders
        .findById(id)
        .map(OrderSummary::of)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  /** Continues on another thread, so that only the first query belongs to the recorded request. */
  @GetMapping("/export")
  Callable<String> export() {
    long count = orders.count();
    return () -> "reference,customer\n" + count + " orders";
  }
}
