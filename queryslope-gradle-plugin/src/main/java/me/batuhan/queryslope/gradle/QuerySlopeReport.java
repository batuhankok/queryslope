package me.batuhan.queryslope.gradle;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.work.DisableCachingByDefault;

/**
 * Combines the reports of the project and its subprojects. Projects without a report are ignored.
 *
 * @since 1.0.0
 */
@DisableCachingByDefault(because = "The task evaluates reports and is fast")
public abstract class QuerySlopeReport extends QuerySlopeTask {

  /** The {@code report.json} files to combine. */
  @Internal
  public abstract ConfigurableFileCollection getReportFiles();

  /** The directory for the combined report. */
  @Internal
  public abstract DirectoryProperty getOutputDirectory();

  @Override
  OperationResult run(ReportOperations operations) {
    List<Path> reports =
        getReportFiles().getFiles().stream().map(File::toPath).filter(Files::exists).toList();
    return operations.report(reports, getOutputDirectory().get().getAsFile().toPath());
  }
}
