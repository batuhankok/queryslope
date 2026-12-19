package me.batuhan.queryslope.gradle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * The common behavior of the tasks. They declare no inputs, because the operations have to evaluate
 * the files each time, and a missing report needs an explanation instead of a validation error.
 *
 * @since 1.0.0
 */
@DisableCachingByDefault(because = "The tasks evaluate reports and are fast")
public abstract class QuerySlopeTask extends DefaultTask {

  /** The report of the test run. */
  @Internal
  public abstract RegularFileProperty getReportFile();

  /** The reviewed baseline. */
  @Internal
  public abstract RegularFileProperty getBaselineFile();

  /** Runs the operation and fails the build unless its verdict is {@link Verdict#PASS}. */
  @TaskAction
  public void execute() {
    OperationResult result = run(new ReportOperations(System.getenv()));
    if (result.verdict() == Verdict.ERROR) {
      throw new GradleException(result.message());
    }
    print(result.message());
    if (result.verdict() != Verdict.PASS) {
      throw new GradleException(result.verdict().description());
    }
  }

  abstract OperationResult run(ReportOperations operations);

  final Path report() {
    return getReportFile().get().getAsFile().toPath();
  }

  final Path baseline() {
    return getBaselineFile().get().getAsFile().toPath();
  }

  final Optional<Path> existingBaseline() {
    return Optional.of(baseline()).filter(Files::exists);
  }

  final void print(String message) {
    getLogger().lifecycle(message.stripTrailing());
  }
}
