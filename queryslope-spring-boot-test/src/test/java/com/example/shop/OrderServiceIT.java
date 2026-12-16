package com.example.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.core.StatementCategory;
import me.batuhan.queryslope.junit5.MaxQueries;
import me.batuhan.queryslope.junit5.NoWrites;
import me.batuhan.queryslope.junit5.QueryScalingTest;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@PostgresTest
class OrderServiceIT {

  @Autowired private OrderFixture fixture;
  @Autowired private OrderService orderService;

  @Test
  void shouldReturnTheSameOrdersWithEveryStrategy(QuerySlopeScope scope) {
    fixture.createOrders(25);

    Captured<List<OrderSummary>> lazily = scope.capture(() -> orderService.findAllLazily());
    Captured<List<OrderSummary>> withJoin = scope.capture(() -> orderService.findAllWithJoin());

    assertThat(lazily.value()).hasSize(25).doesNotHaveDuplicates();
    assertThat(withJoin.value()).isEqualTo(lazily.value());
    assertThat(orderService.findAllWithJdbcLookups()).isEqualTo(lazily.value());
    assertThat(orderService.findAllWithJdbcJoin()).isEqualTo(lazily.value());
    assertThat(lazily.measurement().executionCount(StatementCategory.SELECT)).isEqualTo(26);
    assertThat(withJoin.measurement().executionCount(StatementCategory.SELECT)).isEqualTo(1);
  }

  @QueryScalingTest(
      sizes = {1, 10, 100, 1000},
      maxQueryGrowthRatio = 1)
  @MaxQueries(1)
  @NoWrites
  void shouldLoadOrdersWithOneQuery(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    List<OrderSummary> orders = scope.capture(() -> orderService.findAllWithJoin()).value();

    assertThat(orders).hasSize(size);
  }

  @QueryScalingTest(sizes = {1, 10, 100, 1000})
  void shouldLoadOrdersWithOneJdbcQuery(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    List<OrderSummary> orders = scope.capture(() -> orderService.findAllWithJdbcJoin()).value();

    assertThat(orders).hasSize(size);
  }
}
