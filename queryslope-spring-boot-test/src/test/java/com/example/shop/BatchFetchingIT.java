package com.example.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.junit5.QueryScalingTest;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@PostgresTest
@TestPropertySource(
    properties =
        "spring.jpa.properties.hibernate.default_batch_fetch_size=" + BatchFetchingIT.BATCH)
class BatchFetchingIT {

  static final int BATCH = 5;

  @Autowired private OrderFixture fixture;
  @Autowired private OrderService orderService;

  @QueryScalingTest(sizes = {1, 10, 100, 1000})
  void shouldAcceptOneQueryPerBatch(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    Captured<List<OrderSummary>> orders = scope.capture(() -> orderService.findAllLazily());

    assertThat(orders.value()).hasSize(size).doesNotHaveDuplicates();
    assertThat(orders.measurement().executionCount()).isEqualTo(1 + (size + BATCH - 1) / BATCH);
  }
}
