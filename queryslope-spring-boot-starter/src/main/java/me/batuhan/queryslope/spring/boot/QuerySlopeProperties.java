package me.batuhan.queryslope.spring.boot;

import java.time.Duration;
import java.util.List;
import me.batuhan.queryslope.analysis.QueryFindings;
import me.batuhan.queryslope.server.DashboardServer;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The settings of the starter.
 *
 * @param enabled Whether to record requests and start the dashboard.
 * @param server The local HTTP server of the dashboard.
 * @param historySize Number of requests to keep in memory.
 * @param slowQueryThreshold Duration from which a query is reported as slow.
 * @param minRepetitions Number of executions of the same query in one request from which it is
 *     reported as repeated.
 * @param applicationPackages Packages whose classes are reported as the origin of a query. The
 *     packages of the auto-configuration are used by default.
 * @param reportFile Path of a report.json file to show next to the requests.
 * @param baselineFile Path of a baseline to compare the report with.
 * @since 1.0.0
 */
@ConfigurationProperties("queryslope")
public record QuerySlopeProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue Server server,
    @DefaultValue("200") int historySize,
    @DefaultValue("100ms") Duration slowQueryThreshold,
    @DefaultValue("" + QueryFindings.DEFAULT_MIN_REPETITIONS) int minRepetitions,
    @DefaultValue List<String> applicationPackages,
    String reportFile,
    String baselineFile) {

  public QuerySlopeProperties {
    applicationPackages = List.copyOf(applicationPackages);
  }

  /**
   * The settings of the server.
   *
   * @param port Port on the loopback address. Use 0 for any free port.
   * @param path Path of the dashboard.
   */
  public record Server(
      @DefaultValue("" + DashboardServer.DEFAULT_PORT) int port,
      @DefaultValue(DashboardServer.DEFAULT_PATH) String path) {}
}
