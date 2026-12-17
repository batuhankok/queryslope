package me.batuhan.queryslope.junit5;

import java.nio.file.Path;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.testkit.engine.EngineExecutionResults;
import org.junit.platform.testkit.engine.EngineTestKit;

/**
 * Runs nested fixture classes, which Surefire does not discover because they are not top level
 * tests.
 */
final class Fixtures {

  private Fixtures() {}

  static EngineExecutionResults run(Class<?> fixture) {
    return EngineTestKit.engine("junit-jupiter")
        .configurationParameter("queryslope.report.enabled", "false")
        .selectors(DiscoverySelectors.selectClass(fixture))
        .execute();
  }

  static EngineExecutionResults runWithReport(Path directory, Class<?>... fixtures) {
    EngineTestKit.Builder kit =
        EngineTestKit.engine("junit-jupiter")
            .configurationParameter("queryslope.report.directory", directory.toString())
            .configurationParameter("queryslope.module", "shop");
    for (Class<?> fixture : fixtures) {
      kit.selectors(DiscoverySelectors.selectClass(fixture));
    }
    return kit.execute();
  }

  static EngineExecutionResults runConcurrently(Class<?>... fixtures) {
    EngineTestKit.Builder kit =
        EngineTestKit.engine("junit-jupiter")
            .configurationParameter("queryslope.report.enabled", "false")
            .configurationParameter("junit.jupiter.execution.parallel.enabled", "true")
            .configurationParameter("junit.jupiter.execution.parallel.mode.default", "concurrent")
            .configurationParameter("junit.jupiter.execution.parallel.config.strategy", "fixed")
            .configurationParameter(
                "junit.jupiter.execution.parallel.config.fixed.parallelism", "4");
    for (Class<?> fixture : fixtures) {
      kit.selectors(DiscoverySelectors.selectClass(fixture));
    }
    return kit.execute();
  }

  static String failureOf(EngineExecutionResults results, String displayName) {
    return results.allEvents().failed().stream()
        .filter(event -> event.getTestDescriptor().getDisplayName().equals(displayName))
        .map(event ->
            event
                .getRequiredPayload(org.junit.platform.engine.TestExecutionResult.class)
                .getThrowable()
                .orElseThrow()
                .getMessage())
        .findFirst()
        .orElseThrow(() -> new AssertionError("No failure reported for " + displayName));
  }
}
