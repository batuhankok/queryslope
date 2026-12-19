package me.batuhan.queryslope.maven;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

/** The parameters and the handling of results that all goals share. */
abstract class AbstractReportMojo extends AbstractMojo {

  @Parameter(defaultValue = "${project}", readonly = true, required = true)
  MavenProject project;

  /** The report of the test run. */
  @Parameter(
      property = "queryslope.reportFile",
      defaultValue = "${project.build.directory}/queryslope/report.json")
  File reportFile;

  /** The baseline to compare the report with. */
  @Parameter(
      property = "queryslope.baselineFile",
      defaultValue = "${project.basedir}/.queryslope/baseline.json")
  File baselineFile;

  /** Skips the goal, for example in modules without measured tests. */
  @Parameter(property = "queryslope.skip", defaultValue = "false")
  boolean skip;

  final ReportOperations operations = new ReportOperations();

  @Override
  public final void execute() throws MojoExecutionException, MojoFailureException {
    if (skip) {
      getLog().info("Skipped, because queryslope.skip is set.");
      return;
    }
    if (!appliesToProject()) {
      getLog().info("Skipped, because this project has no tests of its own.");
      return;
    }
    handle(run());
  }

  abstract OperationResult run();

  /** Parent projects have no tests, so a missing report is not an error. */
  boolean appliesToProject() {
    return !project.getPackaging().equals("pom");
  }

  final Path report() {
    return reportFile.toPath();
  }

  final Path baseline() {
    return baselineFile.toPath();
  }

  final Optional<Path> existingBaseline() {
    return Optional.of(baseline()).filter(Files::exists);
  }

  private void handle(OperationResult result) throws MojoExecutionException, MojoFailureException {
    switch (result.verdict()) {
      case PASS -> log(result.message());
      case REGRESSION, INCONCLUSIVE -> {
        log(result.message());
        throw new MojoFailureException(result.verdict().description());
      }
      case ERROR -> throw new MojoExecutionException(result.message());
    }
  }

  final void log(String message) {
    message.lines().forEach(getLog()::info);
  }
}
