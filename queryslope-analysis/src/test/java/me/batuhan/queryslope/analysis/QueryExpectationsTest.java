package me.batuhan.queryslope.analysis;

import static me.batuhan.queryslope.analysis.Queries.CUSTOMERS_BY_IDS;
import static me.batuhan.queryslope.analysis.Queries.CUSTOMER_BY_ID;
import static me.batuhan.queryslope.analysis.Queries.execute;
import static me.batuhan.queryslope.analysis.Queries.executeBatch;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import me.batuhan.queryslope.analysis.QueryFinding.Type;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.QuerySlope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QueryExpectationsTest {

  private static MeasurementAssert check(Measurement measurement) {
    return QuerySlopeAssertions.assertThat(measurement);
  }

  @Test
  void shouldAcceptMeasurementsWithinTheLimits() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          execute(CUSTOMER_BY_ID, 1);
          executeBatch("insert into orders values (?)", 50);
          execute("update customers set active = ?", true);
        });

    assertThatCode(() ->
            check(measurement)
                .hasAtMostQueries(3)
                .hasAtMostSelects(1)
                .hasAtMostInserts(1)
                .hasAtMostUpdates(1)
                .hasNoDeletes()
                .hasNoNPlusOne())
        .doesNotThrowAnyException();
  }

  @Test
  void shouldListTheRecordedQueriesOnFailure() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          execute(CUSTOMER_BY_ID, 1);
          execute(CUSTOMER_BY_ID, 2);
        });

    assertThatThrownBy(() -> check(measurement).hasAtMostQueries(1))
        .isInstanceOf(AssertionError.class)
        .hasMessage(
            """
            Expected at most 1 query but recorded 2.

            Recorded queries:
              2 x select name from customers where id = ?\
            """);
  }

  @Test
  void shouldTreatUnclassifiedStatementsAsPossibleWrites() {
    Measurement measurement = QuerySlope.measure(() -> execute("select 1; delete from orders"));

    assertThatThrownBy(() -> check(measurement).hasNoWrites()).hasMessageContaining("1 UNKNOWN");
    assertThatThrownBy(() -> check(measurement).hasNoDeletes()).hasMessageContaining("1 UNKNOWN");
    assertThatThrownBy(() -> check(measurement).hasAtMostSelects(0))
        .hasMessageContaining("recorded 1");
  }

  @Test
  void shouldRejectWritesOfEveryKind() {
    for (String sql :
        new String[] {
          "insert into orders values (1)",
          "update orders set id = 1",
          "delete from orders",
          "merge into orders using staged on (id = key) when matched then delete",
          "truncate table orders",
          "call archive_orders()"
        }) {
      Measurement measurement = QuerySlope.measure(() -> execute(sql));
      assertThatThrownBy(() -> check(measurement).hasNoWrites())
          .as(sql)
          .isInstanceOf(AssertionError.class);
    }
  }

  @Test
  void shouldSuspectRepeatedQueriesWithDifferentParameters() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          for (int id = 0; id < 5; id++) {
            execute(CUSTOMER_BY_ID, id);
          }
        });

    assertThatThrownBy(() -> check(measurement).hasNoNPlusOne())
        .hasMessageContaining("Executed 5 times with 5 different parameters.");
    assertThatCode(() -> check(measurement).hasNoNPlusOne(6)).doesNotThrowAnyException();
  }

  @Test
  void shouldNotSuspectOtherRepetition() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          for (int i = 0; i < 10; i++) {
            execute("select rate from exchange_rates where currency = ?", "EUR");
            execute("select name from products where id = ?", i % 2);
            execute(CUSTOMERS_BY_IDS, i, i + 100);
          }
        });

    assertThatCode(() -> check(measurement).hasNoNPlusOne()).doesNotThrowAnyException();
    assertThat(QueryFindings.repeated(measurement, 5))
        .extracting(QueryFinding::type)
        .containsExactly(
            Type.REPEATED_IDENTICAL_QUERY, Type.REPEATED_QUERY, Type.REPEATED_BATCH_LOOKUP);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "select name from customers where id in (?, ?)",
        "select name from customers where id = any (?)",
        "select name from customers where id = any(?)",
        "select name from customers where array_contains(?,id)",
        "select name from customers where array_contains(?, id)"
      })
  void shouldRecognizeBatchLookups(String sql) {
    Measurement measurement =
        QuerySlope.measure(() -> {
          for (int i = 0; i < 5; i++) {
            execute(sql, i);
          }
        });

    assertThat(QueryFindings.repeated(measurement, 5))
        .extracting(QueryFinding::type)
        .containsExactly(Type.REPEATED_BATCH_LOOKUP);
  }

  @Test
  void shouldFindSlowQueries() {
    Measurement measurement = QuerySlope.measure(() -> execute(CUSTOMER_BY_ID, 1));

    assertThat(QueryFindings.slow(measurement, Duration.ofNanos(-1)))
        .extracting(QueryFinding::type)
        .containsExactly(Type.SLOW_QUERY);
    assertThat(QueryFindings.slow(measurement, Duration.ofMinutes(1))).isEmpty();
  }

  @Test
  void shouldRejectIncompleteMeasurementsUnlessAllowed() {
    Measurement measurement =
        QuerySlope.attempt(
                () -> {
                  Thread worker = new Thread(() -> execute(CUSTOMER_BY_ID, 1));
                  worker.start();
                  worker.join();
                  return null;
                })
            .measurement();

    assertThatThrownBy(() -> check(measurement).hasAtMostQueries(10))
        .hasMessageContaining(
            "The measurement is incomplete. Executions on other threads without a measurement: 1.");
    assertThatCode(() -> check(measurement).allowingIncompleteMeasurement().hasAtMostQueries(10))
        .doesNotThrowAnyException();
  }

  @Test
  void shouldNameTheConfiguredLimits() {
    QueryExpectations expectations =
        QueryExpectations.none().maxQueries(2).noWrites().noNPlusOne(5);

    assertThat(expectations.limits())
        .containsOnly(
            Map.entry("maxQueries", 2), Map.entry("noWrites", 0), Map.entry("noNPlusOne", 5));
  }

  @Test
  void shouldRejectInvalidLimits() {
    assertThatIllegalArgumentException().isThrownBy(() -> QueryExpectations.none().maxQueries(-1));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> QueryFindings.repeated(QuerySlope.measure(() -> {}), 1));
  }
}
