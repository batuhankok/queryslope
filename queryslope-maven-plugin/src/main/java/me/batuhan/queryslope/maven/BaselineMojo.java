package me.batuhan.queryslope.maven;

import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Accepts the report as the baseline. Review and commit the file. The goal does not run the tests
 * and refuses to run on CI servers.
 *
 * @since 1.0.0
 */
@Mojo(name = "baseline", threadSafe = true)
public class BaselineMojo extends AbstractReportMojo {

  /** Whether to replace an existing baseline. */
  @Parameter(property = "queryslope.replace", defaultValue = "false")
  private boolean replace;

  @Override
  OperationResult run() {
    return operations.record(report(), baseline(), replace);
  }
}
