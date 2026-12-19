package me.batuhan.queryslope.gradle;

import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.options.Option;
import org.gradle.work.DisableCachingByDefault;

/**
 * Compares the report with the baseline, and updates the report to include the comparison. Unlike
 * {@link QuerySlopeCheck}, this task ignores violated limits and requires a baseline.
 *
 * @since 1.0.0
 */
@DisableCachingByDefault(because = "The task evaluates reports and is fast")
public abstract class QuerySlopeCompare extends QuerySlopeServerTask {

  /** Whether to show the comparison in the browser before the build continues. */
  @Internal
  @Option(option = "serve", description = "Show the comparison in the browser")
  public abstract Property<Boolean> getServe();

  @Override
  OperationResult run(ReportOperations operations) {
    OperationResult result =
        operations.compare(baseline(), report(), Optional.of(report().getParent()));
    if (!getServe().get() || result.verdict() == Verdict.ERROR) {
      return result;
    }
    print(result.message());
    OperationResult served = serve(operations, Optional.of(baseline()));
    return served.verdict() == Verdict.ERROR ? served : result;
  }
}
