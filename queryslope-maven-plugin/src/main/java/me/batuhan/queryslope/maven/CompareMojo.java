package me.batuhan.queryslope.maven;

import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Compares the report with the baseline, and updates the report to include the comparison. Unlike
 * {@code check}, this goal ignores violated limits and requires a baseline.
 *
 * @since 1.0.0
 */
@Mojo(name = "compare", threadSafe = true)
public class CompareMojo extends AbstractServeMojo {

  /** Whether to show the comparison in the browser before the build continues. */
  @Parameter(property = "queryslope.serve", defaultValue = "false")
  private boolean serve;

  @Override
  OperationResult run() {
    OperationResult result =
        operations.compare(
            baseline(), report(), Optional.of(report().toAbsolutePath().getParent()));
    if (!serve || result.verdict() == Verdict.ERROR) {
      return result;
    }
    log(result.message());
    OperationResult served = serve(Optional.of(baseline()));
    return served.verdict() == Verdict.ERROR ? served : result;
  }
}
