package me.batuhan.queryslope.examples.jdbc;

import java.sql.SQLException;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;

/** Prints how many queries each repository method executes as the number of orders grows. */
public final class QuickstartApplication {

  private QuickstartApplication() {}

  /** Runs the example. */
  public static void main(String[] args) throws SQLException {
    System.out.printf("%6s  %16s  %5s%n", "orders", "lookup per order", "join");
    for (int orders : new int[] {1, 10, 100, 1000}) {
      try (ShopDatabase database = new ShopDatabase(orders)) {
        OrderRepository repository =
            new OrderRepository(QuerySlopeDataSource.wrap(database.dataSource()));

        Measurement lookup = QuerySlope.measure(() -> repository.findAllWithLookupPerOrder());
        Measurement join = QuerySlope.measure(() -> repository.findAllWithJoin());

        System.out.printf(
            "%6d  %16d  %5d%n", orders, lookup.executionCount(), join.executionCount());
      }
    }
  }
}
