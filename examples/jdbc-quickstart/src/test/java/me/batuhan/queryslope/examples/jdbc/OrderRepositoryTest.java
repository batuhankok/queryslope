package me.batuhan.queryslope.examples.jdbc;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.List;
import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.examples.jdbc.OrderRepository.OrderSummary;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OrderRepositoryTest {

  @ParameterizedTest
  @ValueSource(ints = {1, 10, 100})
  void shouldReturnTheSameOrdersWithASingleJoinedQuery(int orders) throws SQLException {
    try (ShopDatabase database = new ShopDatabase(orders)) {
      OrderRepository repository =
          new OrderRepository(QuerySlopeDataSource.wrap(database.dataSource()));

      Captured<List<OrderSummary>> lookup =
          QuerySlope.capture(() -> repository.findAllWithLookupPerOrder());
      Captured<List<OrderSummary>> join = QuerySlope.capture(() -> repository.findAllWithJoin());

      assertThat(join.value()).hasSize(orders).isEqualTo(lookup.value());
      assertThat(lookup.measurement().executionCount()).isEqualTo(orders + 1);
      assertThat(join.measurement().executionCount()).isEqualTo(1);
      assertThat(join.measurement().isComplete()).isTrue();
    }
  }
}
