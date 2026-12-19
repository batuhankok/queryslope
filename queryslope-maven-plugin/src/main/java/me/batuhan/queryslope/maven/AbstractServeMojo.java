package me.batuhan.queryslope.maven;

import java.nio.file.Path;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.server.DashboardContent.ReportFiles;
import me.batuhan.queryslope.server.DashboardServer;
import me.batuhan.queryslope.server.ReportServer;
import org.apache.maven.plugins.annotations.Parameter;

/** The parameters of goals that can start the server. */
abstract class AbstractServeMojo extends AbstractReportMojo {

  /** The port on the local machine. Use 0 for any free port. */
  @Parameter(property = "queryslope.port", defaultValue = "" + DashboardServer.DEFAULT_PORT)
  int port;

  /** The path of the dashboard. */
  @Parameter(property = "queryslope.path", defaultValue = DashboardServer.DEFAULT_PATH)
  String path;

  final OperationResult serve(Optional<Path> baseline) {
    return new ReportServer(operations)
        .serve(new ReportFiles(report(), baseline), port, path, this::log);
  }
}
