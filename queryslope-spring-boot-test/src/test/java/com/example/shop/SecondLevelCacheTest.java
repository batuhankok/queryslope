package com.example.shop;

import static org.assertj.core.api.Assertions.assertThat;

import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import me.batuhan.queryslope.spring.test.EnableQuerySlope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Commits its fixture, because entities reach the second-level cache only after a commit. */
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:second-level-cache",
      "spring.jpa.properties.hibernate.cache.use_second_level_cache=true",
      "spring.jpa.properties.hibernate.cache.region.factory_class=jcache",
      "spring.jpa.properties.hibernate.javax.cache.missing_cache_strategy=create"
    })
@EnableQuerySlope
class SecondLevelCacheTest {

  @Autowired private OrderFixture fixture;
  @Autowired private OrderService orderService;

  @BeforeEach
  void createOrdersAndFillTheCache() {
    fixture.createOrders(10);
    orderService.findAllLazily();
  }

  @AfterEach
  void deleteOrders() {
    fixture.deleteAll();
  }

  @Test
  void shouldEvictTheSecondLevelCacheBeforeAMeasurement(QuerySlopeScope scope) {
    Measurement cached = QuerySlope.measure(() -> orderService.findAllLazily());
    Measurement evicted = scope.measure(() -> orderService.findAllLazily());

    assertThat(cached.executionCount()).isEqualTo(1);
    assertThat(evicted.executionCount()).isEqualTo(11);
  }
}
