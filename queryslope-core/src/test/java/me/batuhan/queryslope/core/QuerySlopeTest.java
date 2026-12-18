package me.batuhan.queryslope.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import me.batuhan.queryslope.core.SqlShape.Omission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class QuerySlopeTest {

  private static void execute(String sql) {
    ExecutionRecorder.start()
        .finish(() -> ExecutedSql.single(sql, SqlSyntax.STANDARD, List.of()), null);
  }

  private static void executeFailing(String sql, Throwable failure) {
    ExecutionRecorder.start()
        .finish(() -> ExecutedSql.single(sql, SqlSyntax.STANDARD, List.of()), failure);
  }

  @AfterEach
  void verifyNoCaptureLeaked() {
    assertThat(ActiveCapture.current()).isNull();
  }

  @Test
  void shouldExcludeStatementsOutsideTheCallback() {
    execute("insert into orders values (1)");
    Captured<String> captured =
        QuerySlope.capture(() -> {
          execute("select name from customers where id = 1");
          execute("select name from customers where id = 2");
          execute("delete from orders");
          return "Ada";
        });
    execute("delete from orders");

    Measurement measurement = captured.measurement();
    assertThat(captured.value()).isEqualTo("Ada");
    assertThat(measurement.executionCount()).isEqualTo(3);
    assertThat(measurement.statementCount()).isEqualTo(3);
    assertThat(measurement.executionCount(StatementCategory.SELECT)).isEqualTo(2);
    assertThat(measurement.executionCount(StatementCategory.INSERT)).isZero();
    assertThat(measurement.isComplete()).isTrue();
    assertThat(measurement.isTruncated()).isFalse();
    assertThat(measurement.elapsed()).isGreaterThanOrEqualTo(measurement.executionTime());
    assertThat(measurement.shapes())
        .extracting(ShapeStatistics::executions)
        .containsExactly(2L, 1L);
    assertThat(measurement.executions())
        .extracting(QueryExecution::sequence)
        .containsExactly(1L, 2L, 3L);
  }

  @Test
  void shouldCountBatchEntriesSeparatelyFromExecutions() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          ExecutionRecorder.start()
              .finish(
                  () ->
                      ExecutedSql.preparedBatch(
                          "insert into orders values (?)", 50, SqlSyntax.STANDARD),
                  null);
          ExecutionRecorder.start()
              .finish(
                  () ->
                      ExecutedSql.statementBatch(
                          List.of(
                              "insert into orders values (1)",
                              "update customers set active = 1",
                              "update customers set active = 0"),
                          SqlSyntax.STANDARD),
                  null);
          execute("select 1");
        });

    assertThat(measurement.executionCount()).isEqualTo(3);
    assertThat(measurement.statementCount()).isEqualTo(54);
    assertThat(measurement.batchExecutionCount()).isEqualTo(2);
    assertThat(measurement.batchEntryCount()).isEqualTo(53);
    assertThat(measurement.executionCount(StatementCategory.INSERT)).isEqualTo(2);
    assertThat(measurement.statementCount(StatementCategory.INSERT)).isEqualTo(51);
    assertThat(measurement.executionCount(StatementCategory.UPDATE)).isEqualTo(1);
    assertThat(measurement.statementCount(StatementCategory.UPDATE)).isEqualTo(2);
    assertThat(measurement.executions().get(1).shapes()).hasSize(2);
  }

  @Test
  void shouldRecordWhenEachExecutionStarted() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          execute("select 1");
          execute("select 2");
        });

    QueryExecution first = measurement.executions().get(0);
    QueryExecution second = measurement.executions().get(1);
    assertThat(first.startOffset()).isGreaterThanOrEqualTo(Duration.ZERO);
    assertThat(second.startOffset())
        .isGreaterThanOrEqualTo(first.startOffset().plus(first.duration()));
    assertThat(second.startOffset().plus(second.duration()))
        .isLessThanOrEqualTo(measurement.elapsed());
  }

  @Test
  void shouldIncludeNestedExecutionsInTheEnclosingCapture() {
    List<Measurement> inner = new ArrayList<>();

    Measurement outer =
        QuerySlope.measure(() -> {
          execute("select 1");
          inner.add(QuerySlope.measure(() -> execute("delete from orders")));
          execute("select 2");
        });

    assertThat(inner.get(0).executionCount()).isEqualTo(1);
    assertThat(inner.get(0).executionCount(StatementCategory.SELECT)).isZero();
    assertThat(outer.executionCount()).isEqualTo(3);
  }

  @Test
  void shouldRestoreTheEnclosingCaptureAfterNestedFailure() {
    Measurement outer =
        QuerySlope.measure(() -> {
          assertThatThrownBy(() ->
                  QuerySlope.measure(() -> {
                    throw new IOException("boom");
                  }))
              .isInstanceOf(IOException.class);
          execute("select 1");
        });

    assertThat(outer.executionCount()).isEqualTo(1);
  }

  @Test
  void shouldPropagateTheOriginalException() {
    IOException original = new IOException("boom");

    assertThatThrownBy(() ->
            QuerySlope.capture(() -> {
              throw original;
            }))
        .isSameAs(original)
        .hasNoSuppressedExceptions();
  }

  @Test
  void shouldKeepTheMeasurementOfAFailedAttempt() {
    AssertionError original = new AssertionError("secret value");

    Attempt<Object> attempt =
        QuerySlope.attempt(() -> {
          execute("select 1");
          throw original;
        });

    assertThat(attempt.failure()).containsSame(original);
    assertThat(attempt.measurement().executionCount()).isEqualTo(1);
    assertThat(attempt.toString()).doesNotContain("secret");
    assertThatIllegalStateException().isThrownBy(attempt::value).withCause(original);
    assertThat(QuerySlope.attempt(() -> 7).value()).isEqualTo(7);
  }

  @Test
  void shouldDescribeFailuresWithoutTheirMessage() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          executeFailing(
              "insert into orders values (1)", new SQLException("duplicate secret", "23505"));
          executeFailing("insert into orders values (1)", new SQLException("other", "secret"));
          execute("insert into orders values (1)");
        });

    assertThat(measurement.executionCount()).isEqualTo(3);
    assertThat(measurement.failedExecutionCount()).isEqualTo(2);
    assertThat(measurement.shapes())
        .singleElement()
        .extracting(ShapeStatistics::failedExecutions)
        .isEqualTo(2L);
    ExecutionFailure failure = measurement.executions().get(0).failure().orElseThrow();
    assertThat(failure.exceptionType()).isEqualTo("java.sql.SQLException");
    assertThat(failure.sqlState()).contains("23505");
    assertThat(measurement.executions().get(1).failure().orElseThrow().sqlState()).isEmpty();
    assertThat(measurement.executions().toString()).doesNotContain("secret");
  }

  @Test
  void shouldKeepCountsExactWhenDetailsAreTruncated() {
    Measurement measurement =
        QuerySlope.measure(
            CaptureOptions.DEFAULT.withLimits(new CaptureLimits(5, 2, 100)),
            () -> {
              for (int i = 0; i < 10; i++) {
                execute("select column_" + i + " from customers");
              }
              execute("select column_0 from customers");
            });

    assertThat(measurement.isTruncated()).isTrue();
    assertThat(measurement.isComplete()).isTrue();
    assertThat(measurement.executionCount(StatementCategory.SELECT)).isEqualTo(11);
    assertThat(measurement.executions()).hasSize(5);
    assertThat(measurement.droppedExecutionDetailCount()).isEqualTo(6);
    assertThat(measurement.shapes()).hasSize(3);
    assertThat(measurement.shapes().get(0).executions()).isEqualTo(2);
    ShapeStatistics overflow = measurement.shapes().get(2);
    assertThat(overflow.shape().omission()).contains(Omission.LIMIT_REACHED);
    assertThat(overflow.executions()).isEqualTo(8);
    assertThat(measurement.toString()).contains("truncated");
  }

  @Test
  void shouldIsolateConcurrentCaptures() throws Exception {
    int threads = 8;
    CountDownLatch allOpen = new CountDownLatch(threads);
    ExecutorService executor = Executors.newFixedThreadPool(threads);
    try {
      List<Future<Measurement>> results = new ArrayList<>();
      for (int i = 1; i <= threads; i++) {
        int executions = i * 100;
        results.add(
            executor.submit(() ->
                QuerySlope.measure(() -> {
                  allOpen.countDown();
                  assertThat(allOpen.await(10, TimeUnit.SECONDS)).isTrue();
                  for (int n = 0; n < executions; n++) {
                    execute("select 1");
                  }
                })));
      }
      for (int i = 1; i <= threads; i++) {
        Measurement measurement = results.get(i - 1).get(10, TimeUnit.SECONDS);
        assertThat(measurement.executionCount()).isEqualTo(i * 100L);
        assertThat(measurement.isComplete()).isTrue();
      }
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void shouldReportExecutionsOnThreadsWithoutACapture() throws InterruptedException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          Thread worker = new Thread(() -> execute("select 1"));
          worker.start();
          worker.join();
        });

    assertThat(measurement.executionCount()).isZero();
    assertThat(measurement.unattributedExecutionCount()).isEqualTo(1);
    assertThat(measurement.isComplete()).isFalse();
    assertThat(measurement.toString()).contains("incomplete (unattributed=1");
  }

  @Test
  void shouldCountExecutionsThatCannotBeDescribed() {
    Measurement measurement =
        QuerySlope.measure(() ->
            ExecutionRecorder.start()
                .finish(
                    () -> {
                      throw new IllegalStateException("instrumentation bug");
                    },
                    null));

    assertThat(measurement.executionCount(StatementCategory.UNKNOWN)).isEqualTo(1);
    assertThat(measurement.recordingFailureCount()).isEqualTo(1);
    assertThat(measurement.isComplete()).isFalse();
  }

  @Test
  void shouldReturnImmutableResults() {
    Measurement measurement = QuerySlope.measure(() -> execute("select 1"));

    assertThat(measurement.executions()).isUnmodifiable();
    assertThat(measurement.shapes()).isUnmodifiable();
    assertThat(measurement.executions().get(0).shapes()).isUnmodifiable();
  }

  @Test
  void shouldNotExposeTheCapturedValueInToString() {
    assertThat(QuerySlope.capture(() -> "secret").toString()).doesNotContain("secret");
  }

  @Test
  void shouldRejectNonPositiveLimits() {
    assertThatIllegalArgumentException().isThrownBy(() -> new CaptureLimits(0, 1, 1));
    assertThatIllegalArgumentException().isThrownBy(() -> new CaptureLimits(1, 0, 1));
    assertThatIllegalArgumentException().isThrownBy(() -> new CaptureLimits(1, 1, 0));
  }

  private static void executeWith(String sql, Object... parameters) {
    ExecutionRecorder.start()
        .finish(() -> ExecutedSql.single(sql, SqlSyntax.STANDARD, Arrays.asList(parameters)), null);
  }

  @Test
  void shouldCountDistinctInputsWithoutKeepingThem() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          executeWith("select name from customers where id = ?", 1L);
          executeWith("select name from customers where id = ?", 2L);
          executeWith("select name from customers where id = ?", 2L);
          executeWith("select name from customers where id = ?", 2);
          executeWith("select name from customers where id = ?", (Object) null);
        });

    assertThat(measurement.shapes())
        .singleElement()
        .extracting(ShapeStatistics::distinctInputs)
        .isEqualTo(OptionalLong.of(4));
  }

  @Test
  void shouldNotGuessDistinctInputsForOpaqueParametersAndBatches() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          executeWith("select name from customers where id = ?", 1L);
          executeWith("select name from customers where id = ?", new Object());
          ExecutionRecorder.start()
              .finish(
                  () ->
                      ExecutedSql.preparedBatch(
                          "insert into orders values (?)", 2, SqlSyntax.STANDARD),
                  null);
        });

    assertThat(measurement.shapes())
        .extracting(ShapeStatistics::distinctInputs)
        .containsOnly(OptionalLong.empty());
  }

  @Test
  void shouldReportThatNoDataSourceIsInstrumented() {
    // Nothing in this module registers instrumentation.
    assertThat(QuerySlope.measure(() -> {}).isInstrumentationPresent()).isFalse();
  }

  private enum Status {
    PAID;

    @Override
    public String toString() {
      throw new IllegalStateException("not printable");
    }
  }

  @Test
  void shouldCompareDatesAndEnumsPrecisely() {
    Measurement measurement =
        QuerySlope.measure(() -> {
          executeWith("select id from orders where created = ?", new Date(1_000));
          executeWith("select id from orders where created = ?", new Date(1_001));
          executeWith("select id from orders where created = ?", Status.PAID);
        });

    assertThat(measurement.shapes().get(0).distinctInputs()).isEqualTo(OptionalLong.of(3));
  }

  @Test
  void shouldStopComparingInputsAtTheLimit() {
    CaptureOptions options = CaptureOptions.DEFAULT.withLimits(new CaptureLimits(1, 10, 100));
    Measurement measurement =
        QuerySlope.measure(
            options,
            () -> {
              executeWith("select name from customers where id = ?", 1);
              executeWith("select name from customers where id = ?", 1);
              executeWith("select name from products where id = ?", 1);
            });

    assertThat(measurement.shapes())
        .extracting(ShapeStatistics::distinctInputs)
        .containsExactly(OptionalLong.of(1), OptionalLong.empty());
  }

  @Test
  void shouldLeaveUnknownCallSitesOut() {
    Measurement measurement =
        QuerySlope.measure(
            CaptureOptions.DEFAULT.withCallSitesIn("com.example.shop"),
            () -> execute("select name from customers"));

    assertThat(measurement.shapes().get(0).callSites()).isEmpty();
  }

  @Test
  void shouldIgnoreExcludedThreads() throws InterruptedException {
    Measurement measurement =
        QuerySlope.measure(() -> {
          Thread fixture =
              new Thread(() -> {
                ThreadExclusion outer = ExecutionRecorder.excludeCurrentThread();
                ExecutionRecorder.excludeCurrentThread().close();
                execute("insert into orders values (1)");
                outer.close();
              });
          fixture.start();
          fixture.join();
        });

    assertThat(measurement.isComplete()).isTrue();
    assertThat(ThreadExclusion.isActive()).isFalse();
  }
}
