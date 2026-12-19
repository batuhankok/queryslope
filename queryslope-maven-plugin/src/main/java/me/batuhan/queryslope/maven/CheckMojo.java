package me.batuhan.queryslope.maven;

import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * Fails the build if a limit is violated, or if a query count increased compared with the baseline.
 * The report is updated to include the comparison. Without a baseline, only the limits are checked.
 *
 * @since 1.0.0
 */
@Mojo(name = "check", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class CheckMojo extends AbstractReportMojo {

  @Override
  OperationResult run() {
    return operations.check(
        report(), existingBaseline(), Optional.of(report().toAbsolutePath().getParent()));
  }
}
