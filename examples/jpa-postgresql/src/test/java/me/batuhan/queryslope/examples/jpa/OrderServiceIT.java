package me.batuhan.queryslope.examples.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import me.batuhan.queryslope.examples.jpa.OrderService.OrderSummary;
import me.batuhan.queryslope.junit5.MaxQueries;
import me.batuhan.queryslope.junit5.MaxUpdates;
import me.batuhan.queryslope.junit5.NoDeletes;
import me.batuhan.queryslope.junit5.NoWrites;
import me.batuhan.queryslope.junit5.QueryScalingTest;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@BookshopTest
class OrderServiceIT {

  @Autowired private OrderFixture fixture;
  @Autowired private OrderRepository orders;
  @Autowired private OrderService orderService;

  private Order order;

  @BeforeEach
  void createOrder() {
    order = fixture.createOrder("A-00001");
  }

  @QueryScalingTest(sizes = {1, 10, 100, 1000})
  @NoWrites
  void shouldListOrdersWithOneQuery(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    List<OrderSummary> summaries = scope.capture(() -> orderService.list()).value();

    assertThat(summaries).hasSize(size + 1).doesNotHaveDuplicates();
  }

  @QueryScalingTest(
      sizes = {25, 100, 400, 1000},
      maxQueryGrowthRatio = 25)
  void shouldLoadTitlesInBatches(int size, QuerySlopeScope scope) {
    fixture.createOrders(size - 1);

    long titles = scope.capture(() -> orderService.countTitles()).value();

    assertThat(titles).isEqualTo(2L * size);
  }

  @Test
  @MaxQueries(3)
  @MaxUpdates(1)
  @NoDeletes
  void shouldShipAnOrderWithOneUpdate() {
    orderService.ship(order.getId());

    assertThat(orders.findById(order.getId())).get().matches(Order::isShipped);
  }
}
