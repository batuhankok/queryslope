package me.batuhan.queryslope.junit5;

import static me.batuhan.queryslope.junit5.Fixtures.failureOf;
import static org.assertj.core.api.Assertions.assertThat;

import me.batuhan.queryslope.core.Measurement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.platform.testkit.engine.EngineExecutionResults;

class QuerySlopeExtensionTest {

  @MaxQueries(2)
  static class LimitsCase {

    private final ShopDatabase database = new ShopDatabase();

    @BeforeEach
    void createFixture() {
      database.insertCustomers(10);
    }

    @AfterEach
    void removeFixture() {
      database.execute("delete from customers");
    }

    @Test
    @NoWrites
    @NoDeletes
    void withinLimits() {
      database.findEachCustomer(2);
    }

    @Test
    void exceedsClassLimit() {
      database.findEachCustomer(3);
    }

    @Test
    @MaxQueries(3)
    void methodReplacesClassLimit() {
      database.findEachCustomer(3);
    }

    @Test
    @MaxSelects(0)
    @MaxInserts(0)
    @MaxUpdates(0)
    @NoDeletes
    @NoWrites
    void violatesEveryLimit() {
      database.countCustomers();
      database.execute("insert into customers values (100, 'New')");
      database.execute("update customers set name = 'Other'");
      database.execute("delete from customers");
    }

    @Test
    @MaxQueries(100)
    @NoNPlusOne
    @RecordCallSites("me.batuhan.queryslope.junit5")
    void repeatsQuery() {
      database.findEachCustomer(5);
    }

    @Test
    @MaxQueries(0)
    void failsByItself() {
      database.countCustomers();
      throw new IllegalStateException("original");
    }

    @ParameterizedTest(name = "{0} customers")
    @ValueSource(ints = {1, 5})
    void appliesToEachInvocation(int customers) {
      database.findEachCustomer(customers);
    }

    @Nested
    class NestedCase {

      @Test
      void inheritsTheEnclosingLimit() {
        database.findEachCustomer(3);
      }
    }
  }

  @Test
  void shouldEnforceLimitsOnTheTestMethodOnly() {
    EngineExecutionResults results = Fixtures.run(LimitsCase.class);

    results.testEvents().assertStatistics(stats -> stats.started(9).succeeded(3).failed(6));
    assertThat(failureOf(results, "exceedsClassLimit()"))
        .startsWith("Expected at most 2 queries but recorded 3.");
    assertThat(failureOf(results, "violatesEveryLimit()"))
        .contains(
            "Expected at most 2 queries but recorded 4.",
            "Expected at most 0 SELECT executions but recorded 1.",
            "Expected at most 0 INSERT executions but recorded 1.",
            "Expected at most 0 UPDATE executions but recorded 1.",
            "Expected no DELETE statements but recorded 1 DELETE.",
            "Expected no writes but recorded 1 INSERT, 1 UPDATE, 1 DELETE.");
    assertThat(failureOf(results, "repeatsQuery()"))
        .contains("Executed 5 times with 5 different parameters.")
        .contains("at me.batuhan.queryslope.");
    assertThat(failureOf(results, "failsByItself()")).isEqualTo("original");
    assertThat(failureOf(results, "5 customers")).contains("recorded 5");
    assertThat(failureOf(results, "inheritsTheEnclosingLimit()")).contains("recorded 3");
  }

  static class AsynchronousCase {

    private final ShopDatabase database = new ShopDatabase();

    @Test
    @MaxQueries(5)
    void queriesOnAnotherThread() throws InterruptedException {
      Thread worker = new Thread(database::countCustomers);
      worker.start();
      worker.join();
    }
  }

  @Test
  void shouldRejectIncompleteMeasurements() {
    EngineExecutionResults results = Fixtures.run(AsynchronousCase.class);

    assertThat(failureOf(results, "queriesOnAnotherThread()"))
        .contains("The measurement is incomplete.");
  }

  @Test
  @MaxQueries(3)
  void shouldInjectAScope(QuerySlopeScope scope) {
    ShopDatabase database = new ShopDatabase();

    Measurement first = scope.measure(() -> database.countCustomers());
    Measurement second = scope.measure(() -> database.findEachCustomer(1));

    assertThat(first.executionCount()).isEqualTo(1);
    assertThat(second.executionCount()).isEqualTo(1);
  }
}
