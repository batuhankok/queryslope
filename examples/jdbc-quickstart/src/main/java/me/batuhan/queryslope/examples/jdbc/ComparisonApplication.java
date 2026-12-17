package me.batuhan.queryslope.examples.jdbc;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import me.batuhan.queryslope.analysis.ScalingAnalysis;
import me.batuhan.queryslope.analysis.ScalingPolicy;
import me.batuhan.queryslope.analysis.ScalingSample;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.core.ThrowingRunnable;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import me.batuhan.queryslope.reporter.QueryReport;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.ReportWriter;
import me.batuhan.queryslope.reporter.TestReportBuilder;

/**
 * Compares two implementations of the same method as if one had replaced the other. The joined
 * query is the earlier version, and the lookup per order is the later one.
 */
public final class ComparisonApplication {

  private interface Implementation {
    void run(OrderRepository repository) throws SQLException;
  }

  private ComparisonApplication() {}

  /** Writes the reports to the directory in the first argument. */
  public static void main(String[] args) throws SQLException, IOException {
    Path directory = Path.of(args.length > 0 ? args[0] : "target/comparison");
    OperationResult result = compare(directory);
    System.out.println(result.message());
    System.out.println("Open " + directory.resolve("after/report.html") + " for the details.");
  }

  static OperationResult compare(Path directory) throws SQLException, IOException {
    Path before = directory.resolve("before");
    Path after = directory.resolve("after");
    ReportWriter.write(
        report(repository -> repository.findAllWithJoin()), Optional.empty(), before);
    ReportWriter.write(
        report(repository -> repository.findAllWithLookupPerOrder()), Optional.empty(), after);
    return new ReportOperations()
        .compare(before.resolve("report.json"), after.resolve("report.json"), Optional.of(after));
  }

  private static QueryReport report(Implementation implementation) throws SQLException {
    List<ScalingSample> samples = new ArrayList<>();
    for (int orders : new int[] {1, 10, 100, 1000}) {
      try (ShopDatabase database = new ShopDatabase(orders)) {
        OrderRepository repository =
            new OrderRepository(QuerySlopeDataSource.wrap(database.dataSource()));
        ThrowingRunnable<SQLException> work = () -> implementation.run(repository);
        samples.add(ScalingSample.measured(orders, QuerySlope.measure(work)));
      }
    }
    ScalingPolicy policy = ScalingPolicy.DEFAULT;
    return new QueryReport(
        Optional.of(Instant.now()),
        new TreeMap<>(),
        List.of(
            TestReportBuilder.forTest("", "com.example.shop.OrderRepository#findAll()")
                .scaling(ScalingAnalysis.of(samples, policy), policy)));
  }
}
