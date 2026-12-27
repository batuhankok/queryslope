package me.batuhan.queryslope.reporter;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.stream.Stream;
import me.batuhan.queryslope.analysis.Growth;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.core.StatementCategory;
import me.batuhan.queryslope.reporter.TestReport.Counts;
import me.batuhan.queryslope.reporter.TestReport.Kind;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import me.batuhan.queryslope.reporter.TestReport.Policy;
import me.batuhan.queryslope.reporter.TestReport.Sample;
import me.batuhan.queryslope.reporter.TestReport.Statement;
import me.batuhan.queryslope.reporter.TestReport.TotalGrowth;

/** Creates reports with fixed values. */
final class Reports {

  static final String ORDERS = "com.example.shop.OrderServiceTest#shouldLoadOrders(int)";
  static final String CUSTOMER_QUERY = "select name from customers where id = ?";
  static final String JOIN_QUERY =
      "select o.reference, c.name from orders o join customers c on c.id = o.customer_id";

  private Reports() {}

  static QueryReport of(TestReport... tests) {
    return new QueryReport(
        Optional.of(Instant.parse("2026-05-04T10:15:30Z")),
        new TreeMap<>(Map.of("java", List.of("17.0.12"), "hibernate", List.of("6.6.53.Final"))),
        List.of(tests));
  }

  static Counts counts(long executions, boolean complete) {
    return new Counts(
        executions,
        executions,
        0,
        new TreeMap<>(Map.of(StatementCategory.SELECT, executions)),
        complete,
        false,
        OptionalLong.of(1_500 * executions));
  }

  static Sample sample(int size, long executions) {
    return new Sample(OptionalInt.of(size), Status.MEASURED, Optional.of(counts(executions, true)));
  }

  static Sample sample(int size, long executions, long rows) {
    Counts counts = counts(executions, true);
    return new Sample(
        OptionalInt.of(size),
        Status.MEASURED,
        Optional.of(
            new Counts(
                counts.executions(),
                counts.statements(),
                counts.failedExecutions(),
                counts.executionsByCategory(),
                counts.complete(),
                counts.truncated(),
                counts.elapsedMicros(),
                OptionalLong.of(rows),
                OptionalLong.of(2 * rows))));
  }

  private static Statement withRows(Statement statement, Long... rows) {
    return new Statement(
        statement.category(),
        statement.fingerprint(),
        statement.text(),
        statement.executions(),
        statement.growth(),
        statement.nPlusOne(),
        statement.longestMicros(),
        statement.callSites(),
        List.of(rows),
        Stream.of(rows).map(count -> 2 * count).toList());
  }

  static Statement statement(String text, boolean nPlusOne, Long... executions) {
    return new Statement(
        StatementCategory.SELECT,
        Optional.of(Integer.toHexString(text.hashCode())),
        Optional.of(text),
        List.of(executions),
        Optional.of(nPlusOne ? Growth.LINEAR : Growth.CONSTANT),
        nPlusOne,
        OptionalLong.of(900),
        nPlusOne
            ? List.of("com.example.shop.OrderService.summarize(OrderService.java:31)")
            : List.of());
  }

  static TestReport scaling(
      String id,
      Growth growth,
      List<Sample> samples,
      List<String> violations,
      Statement... statements) {
    return new TestReport(
        "",
        id,
        Kind.SCALING,
        samples.stream().anyMatch(sample -> sample.status() == Status.FAILED)
            ? Outcome.FAILED
            : Outcome.PASSED,
        Optional.empty(),
        List.of("PostgreSQL"),
        new TreeMap<>(),
        Optional.of(
            new Policy(
                true, true, OptionalDouble.empty(), OptionalDouble.of(2), OptionalDouble.of(4))),
        violations,
        Optional.of(new TotalGrowth(growth, growth == Growth.LINEAR ? 1 : 0, "Explanation.")),
        samples,
        List.of(statements));
  }

  /** One query for every size. */
  static TestReport joined() {
    return scaling(
        ORDERS,
        Growth.CONSTANT,
        List.of(sample(1, 1), sample(10, 1), sample(100, 1)),
        List.of(),
        statement(JOIN_QUERY, false, 1L, 1L, 1L));
  }

  /** One additional query for each order. */
  static TestReport lazy() {
    return scaling(
        ORDERS,
        Growth.LINEAR,
        List.of(sample(1, 2, 2), sample(10, 11, 20), sample(100, 101, 200)),
        List.of("1 query repeats for each record (N+1)."),
        withRows(statement(CUSTOMER_QUERY, true, 1L, 10L, 100L), 1L, 10L, 100L),
        withRows(
            statement("select reference, customer_id from orders", false, 1L, 1L, 1L),
            1L,
            10L,
            100L));
  }

  static TestReport limited(
      String id, Outcome outcome, long executions, boolean complete, String... violations) {
    return new TestReport(
        "billing",
        id,
        Kind.LIMITS,
        outcome,
        outcome == Outcome.FAILED
            ? Optional.of("java.lang.IllegalStateException")
            : Optional.empty(),
        List.of("H2"),
        new TreeMap<>(Map.of("maxQueries", 2, "noWrites", 0)),
        Optional.empty(),
        List.of(violations),
        Optional.empty(),
        outcome == Outcome.PASSED
            ? List.of(
                new Sample(
                    OptionalInt.empty(),
                    Status.MEASURED,
                    Optional.of(counts(executions, complete))))
            : List.of(),
        List.of());
  }

  /** Covers every kind of result. */
  static QueryReport complete() {
    return of(
        lazy(),
        scaling(
            "com.example.shop.OrderServiceTest#shouldLoadCustomers(int)",
            Growth.INCONCLUSIVE,
            List.of(
                sample(0, 0),
                sample(1, 1),
                new Sample(OptionalInt.of(10), Status.FAILED, Optional.empty())),
            List.of("Size 10: the test failed."),
            statement(CUSTOMER_QUERY, false, 0L, 1L, 0L)),
        limited(
            "com.example.billing.InvoiceTest#shouldStayWithinLimits()", Outcome.PASSED, 2, true),
        limited(
            "com.example.billing.InvoiceTest#shouldCallARemoteService()",
            Outcome.PASSED,
            1,
            false,
            "The measurement is incomplete. Executions on other threads without a measurement: 1."),
        limited("com.example.billing.InvoiceTest#shouldFail()", Outcome.FAILED, 0, true),
        limited("com.example.billing.InvoiceTest#shouldBeSkipped()", Outcome.ABORTED, 0, true));
  }
}
