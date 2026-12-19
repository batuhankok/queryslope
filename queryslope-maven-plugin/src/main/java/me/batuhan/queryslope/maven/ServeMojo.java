package me.batuhan.queryslope.maven;

import java.nio.file.Files;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * Shows the report and, if there is a baseline, their comparison in the browser until the build is
 * stopped with Ctrl+C. The goal does not run the tests and refuses to run on CI servers.
 *
 * @since 1.0.0
 */
@Mojo(name = "serve", aggregator = true, threadSafe = true)
public class ServeMojo extends AbstractServeMojo {

  @Override
  OperationResult run() {
    if (project.getPackaging().equals("pom") && !Files.exists(report())) {
      return new OperationResult(
          Verdict.ERROR, "There is no combined report. Run the tests and queryslope:report first.");
    }
    return serve(existingBaseline());
  }

  /** The combined report of several modules belongs to the parent project. */
  @Override
  boolean appliesToProject() {
    return true;
  }
}
