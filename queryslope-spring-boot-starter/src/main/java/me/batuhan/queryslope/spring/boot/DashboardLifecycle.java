package me.batuhan.queryslope.spring.boot;

import java.io.IOException;
import java.net.BindException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import me.batuhan.queryslope.server.DashboardContent;
import me.batuhan.queryslope.server.DashboardContent.ReportFiles;
import me.batuhan.queryslope.server.DashboardServer;
import me.batuhan.queryslope.server.RequestHistory;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Starts the dashboard after the web server of the application and stops it before. The application
 * keeps running without a dashboard if the port is in use.
 */
final class DashboardLifecycle implements SmartLifecycle {

  private static final Log logger = LogFactory.getLog(DashboardLifecycle.class);

  private final QuerySlopeProperties properties;
  private final RequestHistory history;
  private final List<String> applicationPackages;

  private volatile boolean running;
  private volatile DashboardServer server;

  DashboardLifecycle(
      QuerySlopeProperties properties, RequestHistory history, List<String> applicationPackages) {
    this.properties = properties;
    this.history = history;
    this.applicationPackages = applicationPackages;
  }

  @Override
  public synchronized void start() {
    if (running) {
      return;
    }
    running = true;
    int port = properties.server().port();
    try {
      server = DashboardServer.start(port, properties.server().path(), content());
      logger.info("QuerySlope dashboard available at " + server.url());
    } catch (BindException e) {
      logger.warn(
          "The QuerySlope dashboard was not started, because port "
              + port
              + " is in use. Set queryslope.server.port to another port.");
    } catch (IOException e) {
      logger.warn("The QuerySlope dashboard was not started.", e);
    }
  }

  @Override
  public synchronized void stop() {
    running = false;
    if (server != null) {
      server.close();
      server = null;
      history.clear();
    }
  }

  @Override
  public boolean isRunning() {
    return running;
  }

  /** {@return whether there is a dashboard that can show recorded requests} */
  boolean isServing() {
    return server != null;
  }

  Optional<URI> url() {
    return Optional.ofNullable(server).map(DashboardServer::url);
  }

  private DashboardContent content() {
    Optional<Path> baseline = Optional.ofNullable(properties.baselineFile()).map(Path::of);
    Optional<ReportFiles> report =
        Optional.ofNullable(properties.reportFile())
            .map(file -> new ReportFiles(Path.of(file), baseline));
    return new DashboardContent(Optional.of(history), report, settings());
  }

  private SortedMap<String, String> settings() {
    SortedMap<String, String> settings = new TreeMap<>();
    settings.put("queryslope.server.port", Integer.toString(properties.server().port()));
    settings.put("queryslope.server.path", properties.server().path());
    settings.put("queryslope.history-size", Integer.toString(properties.historySize()));
    settings.put(
        "queryslope.slow-query-threshold", properties.slowQueryThreshold().toMillis() + " ms");
    settings.put("queryslope.min-repetitions", Integer.toString(properties.minRepetitions()));
    settings.put("queryslope.application-packages", String.join(", ", applicationPackages));
    settings.put("queryslope.report-file", orNotSet(properties.reportFile()));
    settings.put("queryslope.baseline-file", orNotSet(properties.baselineFile()));
    return settings;
  }

  private static String orNotSet(String value) {
    return value == null ? "not set" : value;
  }
}
