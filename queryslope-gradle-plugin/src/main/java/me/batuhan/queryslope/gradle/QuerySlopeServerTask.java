package me.batuhan.queryslope.gradle;

import java.nio.file.Path;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.server.DashboardContent.ReportFiles;
import me.batuhan.queryslope.server.ReportServer;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.options.Option;
import org.gradle.work.DisableCachingByDefault;

/**
 * The common behavior of the tasks that can start the server.
 *
 * @since 1.0.0
 */
@DisableCachingByDefault(because = "The task starts a server")
public abstract class QuerySlopeServerTask extends QuerySlopeTask {

  /** The port on the local machine, or 0 for any free port. */
  @Internal
  @Option(option = "port", description = "Port on the local machine, or 0 for any free port")
  public abstract Property<Integer> getPort();

  /** The path of the dashboard. */
  @Internal
  @Option(option = "path", description = "Path of the dashboard")
  public abstract Property<String> getDashboardPath();

  final OperationResult serve(ReportOperations operations, Optional<Path> baseline) {
    return new ReportServer(operations)
        .serve(
            new ReportFiles(report(), baseline),
            getPort().get(),
            getDashboardPath().get(),
            this::print);
  }
}
