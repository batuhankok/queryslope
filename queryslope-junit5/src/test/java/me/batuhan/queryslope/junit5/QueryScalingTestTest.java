package me.batuhan.queryslope.junit5;

import static me.batuhan.queryslope.junit5.Fixtures.failureOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.platform.testkit.engine.EngineExecutionResults;

class QueryScalingTestTest {

  private static final String TEMPLATE = "load(int, QuerySlopeScope)";

  static class ConstantCase {

    private final ShopDatabase database = new ShopDatabase();

    @BeforeEach
    void createFixture(int size) {
      database.insertCustomers(size);
    }

    @QueryScalingTest(sizes = {100, 1, 10})
    @MaxQueries(1)
    void load(int size, QuerySlopeScope scope) {
      assertThat(scope.capture(() -> database.countCustomers()).value()).isEqualTo(size);
    }
  }

  static class NPlusOneCase {

    private final ShopDatabase database = new ShopDatabase();

    @QueryScalingTest(sizes = {1, 10, 100})
    void load(int size, QuerySlopeScope scope) {
      database.insertCustomers(size);
      scope.measure(() -> {
        database.countCustomers();
        database.findEachCustomer(size);
      });
    }
  }

  static class RatioCase {

    private final ShopDatabase database = new ShopDatabase();

    @QueryScalingTest(
        sizes = {1, 10},
        failOnNPlusOne = false,
        failOnInconclusive = false,
        maxQueryGrowthRatio = 2)
    void load(int size, QuerySlopeScope scope) {
      scope.measure(() -> database.findEachCustomer(size));
    }
  }

  /** Each customer has 3 addresses and 4 orders. */
  abstract static class CollectionsCase {

    final ShopDatabase database = new ShopDatabase();

    @BeforeEach
    void createFixture(int size) {
      database.execute("create table addresses (customer_id int)");
      database.execute("create table orders (customer_id int)");
      database.insertCustomers(size);
      database.execute(
          "insert into addresses select c.id from customers c, system_range(1, 3) numbers");
      database.execute(
          "insert into orders select c.id from customers c, system_range(1, 4) numbers");
    }
  }

  static class MultipliedRowsCase extends CollectionsCase {

    @QueryScalingTest(
        sizes = {1, 10, 100},
        maxRowsPerRecord = 8)
    void load(int size, QuerySlopeScope scope) {
      scope.measure(() ->
          database.countRows(
              "select c.id from customers c join addresses a on a.customer_id = c.id"
                  + " join orders o on o.customer_id = c.id"));
    }
  }

  static class SeparateQueriesCase extends CollectionsCase {

    @QueryScalingTest(
        sizes = {1, 10, 100},
        maxRowsPerRecord = 8)
    void load(int size, QuerySlopeScope scope) {
      scope.measure(() -> {
        database.countRows("select id from customers");
        database.countRows("select customer_id from addresses");
        database.countRows("select customer_id from orders");
      });
    }
  }

  @Test
  void shouldRejectACollectionJoinThatMultipliesTheRows() {
    assertThat(failureOf(Fixtures.run(MultipliedRowsCase.class), TEMPLATE))
        .contains("Expected at most 8.00 rows for each additional record but read 12.00.")
        .contains("Growth: CONSTANT.");
  }

  @Test
  void shouldAcceptSeparateQueriesForCollections() {
    Fixtures.run(SeparateQueriesCase.class).allEvents().assertStatistics(stats -> stats.failed(0));
  }

  static class BrokenCase {

    private final ShopDatabase database = new ShopDatabase();

    @QueryScalingTest(sizes = {1, 10, 100, 1000})
    void load(int size, QuerySlopeScope scope) {
      assumeTrue(size != 10, "not today");
      if (size == 100) {
        throw new IllegalStateException("broken fixture");
      }
      if (size == 1) {
        scope.measure(() -> database.countCustomers());
      }
    }
  }

  static class BrokenSetupCase {

    @BeforeEach
    void fail() {
      throw new IllegalStateException("broken setup");
    }

    @QueryScalingTest(sizes = {1, 10, 100})
    void load(int size, QuerySlopeScope scope) {}
  }

  static class AbortedCase {

    @QueryScalingTest(sizes = {1, 10, 100})
    void load(int size, QuerySlopeScope scope) {
      assumeTrue(false);
    }
  }

  static class RepeatedMeasurementCase {

    private final ShopDatabase database = new ShopDatabase();

    @QueryScalingTest(sizes = {1, 10, 100})
    void load(int size, QuerySlopeScope scope) {
      scope.measure(() -> database.countCustomers());
      scope.measure(() -> database.countCustomers());
    }
  }

  static class LimitCase {

    private final ShopDatabase database = new ShopDatabase();

    @QueryScalingTest(
        sizes = {1, 10, 100},
        failOnNPlusOne = false)
    @MaxQueries(10)
    void load(int size, QuerySlopeScope scope) {
      scope.measure(() -> database.findEachCustomer(size));
    }
  }

  static class DuplicateSizesCase {

    @QueryScalingTest(sizes = {1, 1})
    void load(int size, QuerySlopeScope scope) {}
  }

  @Test
  void shouldPassForAConstantNumberOfQueries() {
    EngineExecutionResults results = Fixtures.run(ConstantCase.class);

    results.allEvents().failed().assertEventsMatchExactly();
    results.testEvents().assertStatistics(stats -> stats.succeeded(3));
  }

  @Test
  void shouldFailTheTestMethodAfterAllInvocationsPassed() {
    EngineExecutionResults results = Fixtures.run(NPlusOneCase.class);

    results.testEvents().assertStatistics(stats -> stats.succeeded(3).failed(0));
    results.containerEvents().assertStatistics(stats -> stats.failed(1));
    assertThat(failureOf(results, TEMPLATE))
        .contains("Query scaling check failed for NPlusOneCase.load")
        .contains("1 query repeats for each record (N+1).")
        .contains("executions by size: 1=1, 10=10, 100=100");
  }

  @Test
  void shouldApplyTheGrowthRatio() {
    assertThat(failureOf(Fixtures.run(RatioCase.class), TEMPLATE))
        .contains("Expected the query count to grow at most 2.0 times but it grew from 1 to 10.");
  }

  @Test
  void shouldReconcileFailedAbortedAndMissingSamples() {
    EngineExecutionResults results = Fixtures.run(BrokenCase.class);

    results.testEvents().assertStatistics(stats -> stats.succeeded(2).failed(1).aborted(1));
    assertThat(failureOf(results, TEMPLATE))
        .contains("Size 100: the test failed.")
        .contains("Size 1000: the test did not measure anything.")
        .contains("10  the test was aborted")
        .contains("Not every requested size was measured.");
  }

  @Test
  void shouldReportFailedFixtures() {
    assertThat(failureOf(Fixtures.run(BrokenSetupCase.class), TEMPLATE))
        .contains("Size 1: the test failed.");
  }

  @Test
  void shouldNotFailWhenEveryInvocationIsAborted() {
    EngineExecutionResults results = Fixtures.run(AbortedCase.class);

    results.allEvents().failed().assertEventsMatchExactly();
    results.testEvents().assertStatistics(stats -> stats.aborted(3));
  }

  @Test
  void shouldRejectASecondMeasurement() {
    assertThat(failureOf(Fixtures.run(RepeatedMeasurementCase.class), "size 10"))
        .contains("must measure exactly once");
  }

  @Test
  void shouldApplyLimitsToEachSize() {
    EngineExecutionResults results = Fixtures.run(LimitCase.class);

    results.testEvents().assertStatistics(stats -> stats.succeeded(2).failed(1));
    assertThat(failureOf(results, "size 100")).contains("Expected at most 10 queries");
  }

  @Test
  void shouldRejectDuplicateSizes() {
    assertThat(failureOf(Fixtures.run(DuplicateSizesCase.class), TEMPLATE))
        .contains("no duplicates");
  }

  @Test
  void shouldSupportParallelExecution() {
    for (int run = 0; run < 10; run++) {
      EngineExecutionResults results =
          Fixtures.runConcurrently(
              ConstantCase.class, NPlusOneCase.class, QuerySlopeExtensionTest.LimitsCase.class);

      // Only the failures that also occur sequentially are allowed.
      results.testEvents().assertStatistics(stats -> stats.started(15).failed(6));
      assertThat(failureOf(results, TEMPLATE)).contains("executions by size: 1=1, 10=10, 100=100");
      results.containerEvents().assertStatistics(stats -> stats.failed(1));
    }
  }
}
