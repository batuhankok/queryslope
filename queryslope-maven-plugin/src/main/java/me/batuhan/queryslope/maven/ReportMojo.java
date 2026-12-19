package me.batuhan.queryslope.maven;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Combines the reports of all modules of the build and writes the result to the directory of the
 * project where Maven was started. Modules without a report are ignored.
 *
 * @since 1.0.0
 */
@Mojo(name = "report", aggregator = true, threadSafe = true)
public class ReportMojo extends AbstractReportMojo {

  @Parameter(defaultValue = "${session}", readonly = true, required = true)
  private MavenSession session;

  /** The directory for the combined report. */
  @Parameter(
      property = "queryslope.outputDirectory",
      defaultValue = "${project.build.directory}/queryslope")
  private File outputDirectory;

  @Override
  OperationResult run() {
    List<Path> reports =
        session.getProjects().stream()
            .filter(module -> !module.getPackaging().equals("pom"))
            .map(module -> Path.of(module.getBuild().getDirectory(), "queryslope", "report.json"))
            .filter(Files::exists)
            .toList();
    return operations.report(reports, outputDirectory.toPath());
  }

  @Override
  boolean appliesToProject() {
    return true;
  }
}
