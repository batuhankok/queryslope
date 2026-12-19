package me.batuhan.queryslope.gradle;

import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.gradle.work.DisableCachingByDefault;

/**
 * Shows the report and, if there is a baseline, their comparison in the browser until the build is
 * cancelled.
 *
 * @since 1.0.0
 */
@DisableCachingByDefault(because = "The task starts a server")
public abstract class QuerySlopeServe extends QuerySlopeServerTask {

  @Override
  OperationResult run(ReportOperations operations) {
    return serve(operations, existingBaseline());
  }
}
