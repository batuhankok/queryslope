package com.example.shop;

import me.batuhan.queryslope.junit5.QueryScalingTest;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import me.batuhan.queryslope.spring.test.EnableQuerySlope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Hibernate loads batches on H2 with a different statement than on PostgreSQL. */
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:batch-fetching",
      "spring.jpa.properties.hibernate.default_batch_fetch_size=5"
    })
@EnableQuerySlope
@Transactional
class BatchFetchingTest {

  @Autowired private OrderFixture fixture;
  @Autowired private OrderService orderService;

  @QueryScalingTest(sizes = {1, 10, 100})
  void shouldAcceptOneQueryPerBatch(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    scope.measure(() -> orderService.findAllLazily());
  }
}
