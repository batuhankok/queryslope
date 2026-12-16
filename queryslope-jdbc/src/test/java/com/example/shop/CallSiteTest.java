package com.example.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import me.batuhan.queryslope.core.CallSite;
import me.batuhan.queryslope.core.CaptureOptions;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

/**
 * Lives outside the library packages, because applications never share a package with QuerySlope.
 */
class CallSiteTest {

  private final DataSource dataSource = createDataSource();

  private static DataSource createDataSource() {
    JdbcDataSource h2 = new JdbcDataSource();
    h2.setURL("jdbc:h2:mem:");
    return QuerySlopeDataSource.wrap(h2);
  }

  private void loadOne() throws SQLException {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select 1")) {
      statement.executeQuery();
    }
  }

  private void loadTwo() throws SQLException {
    loadOne();
    loadOne();
  }

  @Test
  void shouldReportTheInnermostApplicationMethod() throws SQLException {
    CaptureOptions options = CaptureOptions.DEFAULT.withCallSitesIn("com.example");

    Measurement measurement = QuerySlope.measure(options, () -> loadTwo());

    List<CallSite> callSites = measurement.shapes().get(0).callSites();
    assertThat(callSites)
        .singleElement()
        .satisfies(callSite -> {
          assertThat(callSite.executions()).isEqualTo(2);
          assertThat(callSite.lineNumber()).isPositive();
          assertThat(callSite.toString())
              .startsWith("com.example.shop.CallSiteTest.loadOne(CallSiteTest.java:");
        });
  }

  @Test
  void shouldNotMatchPackagesWithACommonPrefix() throws SQLException {
    CaptureOptions options = CaptureOptions.DEFAULT.withCallSitesIn("com.example.sho");

    Measurement measurement = QuerySlope.measure(options, () -> loadOne());

    assertThat(measurement.shapes().get(0).callSites()).isEmpty();
  }
}
