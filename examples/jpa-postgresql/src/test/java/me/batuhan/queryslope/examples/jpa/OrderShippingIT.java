package me.batuhan.queryslope.examples.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import me.batuhan.queryslope.junit5.MaxQueries;
import me.batuhan.queryslope.junit5.MaxUpdates;
import me.batuhan.queryslope.junit5.NoDeletes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@BookshopTest
class OrderShippingIT {

  @Autowired private OrderFixture fixture;
  @Autowired private OrderRepository orders;
  @Autowired private OrderService orderService;

  private Order order;

  @BeforeEach
  void createOrder() {
    order = fixture.createOrder("A-00001");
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
