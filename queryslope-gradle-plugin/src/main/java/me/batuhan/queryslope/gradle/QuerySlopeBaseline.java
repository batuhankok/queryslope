package me.batuhan.queryslope.gradle;

import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.options.Option;
import org.gradle.work.DisableCachingByDefault;

/**
 * Accepts the report as the baseline. Review and commit the file. The task refuses to run on CI
 * servers.
 *
 * @since 1.0.0
 */
@DisableCachingByDefault(because = "The task writes a source file")
public abstract class QuerySlopeBaseline extends QuerySlopeTask {

  /** Whether to replace an existing baseline. */
  @Internal
  @Option(option = "replace", description = "Replace an existing baseline")
  public abstract Property<Boolean> getReplace();

  @Override
  OperationResult run(ReportOperations operations) {
    return operations.record(report(), baseline(), getReplace().get());
  }
}
