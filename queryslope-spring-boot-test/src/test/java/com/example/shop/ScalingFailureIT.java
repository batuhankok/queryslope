package com.example.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import me.batuhan.queryslope.junit5.NoNPlusOne;
import me.batuhan.queryslope.junit5.QueryScalingTest;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import me.batuhan.queryslope.junit5.RecordCallSites;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.testkit.engine.EngineExecutionResults;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Runs tests that are expected to fail and checks what they report. */
class ScalingFailureIT {

  @PostgresTest
  static class LazyLoadingCase {

    @Autowired private OrderFixture fixture;
    @Autowired private OrderService orderService;

    @QueryScalingTest(sizes = {1, 10, 100, 1000})
    @RecordCallSites
    void shouldLoadOrders(int size, QuerySlopeScope scope) {
      fixture.createOrders(size);
      List<OrderSummary> orders = scope.capture(() -> orderService.findAllLazily()).value();
      assertThat(orders).hasSize(size);
    }
  }

  @PostgresTest
  static class JdbcLookupCase {

    @Autowired private OrderFixture fixture;
    @Autowired private OrderService orderService;

    @QueryScalingTest(sizes = {1, 10, 100})
    void shouldLoadOrders(int size, QuerySlopeScope scope) {
      fixture.createOrders(size);
      scope.measure(() -> orderService.findAllWithJdbcLookups());
    }
  }

  @PostgresTest
  static class SharedCustomerCase {

    @Autowired private OrderFixture fixture;
    @Autowired private OrderService orderService;

    @QueryScalingTest(sizes = {1, 10, 100, 1000})
    void shouldLoadOrders(int size, QuerySlopeScope scope) {
      fixture.createOrders(size, Math.min(size, 5));
      scope.measure(() -> orderService.findAllLazily());
    }
  }

  @PostgresTest
  static class RepetitionCase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private OrderFixture fixture;
    @Autowired private OrderService orderService;

    @BeforeEach
    void createOrders() {
      fixture.createOrders(10);
    }

    @Test
    @NoNPlusOne
    void shouldAllowTheSameQueryToRepeat() {
      for (int i = 0; i < 10; i++) {
        jdbc.queryForObject("select count(*) from orders where reference = ?", Long.class, "A");
      }
    }

    @Test
    @NoNPlusOne
    void shouldRejectLookupsForDifferentCustomers() {
      orderService.findAllWithJdbcLookups();
    }
  }

  private static EngineExecutionResults run(Class<?> testClass) {
    return EngineTestKit.engine("junit-jupiter")
        .selectors(DiscoverySelectors.selectClass(testClass))
        .execute();
  }

  private static String failure(EngineExecutionResults results, Class<?> testClass) {
    return results.allEvents().failed().stream()
        .filter(event ->
            event.getTestDescriptor().getUniqueId().toString().contains(testClass.getName()))
        .map(event -> event.getRequiredPayload(TestExecutionResult.class))
        .map(result -> result.getThrowable().orElseThrow().getMessage())
        .reduce((first, second) -> first + "\n" + second)
        .orElseThrow(() -> new AssertionError("No failure reported for " + testClass));
  }

  @Test
  void shouldReportLazyLoadingAsNPlusOne() {
    EngineExecutionResults results = run(LazyLoadingCase.class);

    results.testEvents().assertStatistics(stats -> stats.succeeded(4));
    assertThat(failure(results, LazyLoadingCase.class))
        .contains("1 query repeats for each record (N+1).")
        .contains("Growth: LINEAR.")
        .contains("from customers")
        .contains("executions by size: 1=1, 10=10, 100=100, 1000=1000")
        .contains("at com.example.shop.OrderService.lambda$summarize$");
  }

  @Test
  void shouldReportJdbcLookupsAsNPlusOne() {
    assertThat(failure(run(JdbcLookupCase.class), JdbcLookupCase.class))
        .contains("N+1 query: select name from customers where id = ?")
        .contains("executions by size: 1=1, 10=10, 100=100");
  }

  @Test
  void shouldNotDrawConclusionsFromSharedCustomers() {
    assertThat(failure(run(SharedCustomerCase.class), SharedCustomerCase.class))
        .contains("The growth is inconclusive.")
        .contains("Check that the fixture creates distinct related records.")
        .doesNotContain("N+1 query");
  }

  @Test
  void shouldDistinguishRepetitionFromNPlusOne() {
    EngineExecutionResults results = run(RepetitionCase.class);

    results.testEvents().assertStatistics(stats -> stats.succeeded(1).failed(1));
    assertThat(failure(results, RepetitionCase.class))
        .contains("Executed 10 times with 10 different parameters.");
  }

  /**
   * Uses its own threads, because Spring passes the transaction of a running test on to threads
   * that JUnit starts in the meantime, which then fail to start their own transaction.
   */
  @Test
  void shouldMeasureExactlyWhenTestsRunInParallel() throws Exception {
    ExecutorService executor = Executors.newFixedThreadPool(3);
    try {
      Future<EngineExecutionResults> lazyLoading =
          executor.submit(() -> run(LazyLoadingCase.class));
      Future<EngineExecutionResults> jdbcLookups = executor.submit(() -> run(JdbcLookupCase.class));
      Future<EngineExecutionResults> joins = executor.submit(() -> run(OrderServiceIT.class));

      joins.get().allEvents().failed().assertEventsMatchExactly();
      assertThat(failure(lazyLoading.get(), LazyLoadingCase.class))
          .contains("1=1, 10=10, 100=100, 1000=1000")
          .doesNotContain("incomplete");
      assertThat(failure(jdbcLookups.get(), JdbcLookupCase.class))
          .contains("1=1, 10=10, 100=100")
          .doesNotContain("incomplete");
    } finally {
      executor.shutdownNow();
    }
  }
}
