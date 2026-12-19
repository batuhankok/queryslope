package me.batuhan.queryslope.examples.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import me.batuhan.queryslope.examples.jpa.OrderService.OrderSummary;
import me.batuhan.queryslope.junit5.QueryScalingTest;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import org.springframework.beans.factory.annotation.Autowired;

/** Fails, because the customer of each order is loaded separately. It runs only on request. */
@BookshopTest
class LazyOrderListDemo {

  @Autowired private OrderFixture fixture;
  @Autowired private OrderService orderService;

  @QueryScalingTest(sizes = {1, 10, 100, 1000})
  void shouldListOrdersWithOneQuery(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    List<OrderSummary> summaries = scope.capture(() -> orderService.listLazily()).value();

    assertThat(summaries).hasSize(size);
  }
}
