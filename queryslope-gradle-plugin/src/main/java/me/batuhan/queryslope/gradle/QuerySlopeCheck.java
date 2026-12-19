package me.batuhan.queryslope.gradle;

import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.gradle.work.DisableCachingByDefault;

/**
 * Fails the build if a limit is violated, or if a query count increased compared with the baseline.
 * The report is updated to include the comparison. Without a baseline, only the limits are checked.
 *
 * @since 1.0.0
 */
@DisableCachingByDefault(because = "The task evaluates reports and is fast")
public abstract class QuerySlopeCheck extends QuerySlopeTask {

  @Override
  OperationResult run(ReportOperations operations) {
    return operations.check(report(), existingBaseline(), Optional.of(report().getParent()));
  }
}
