package me.batuhan.queryslope.junit5;

import java.io.IOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import me.batuhan.queryslope.reporter.QueryReport;
import me.batuhan.queryslope.reporter.ResultStore;
import me.batuhan.queryslope.reporter.TestReport;
import me.batuhan.queryslope.reporter.TestReportBuilder;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Store.CloseableResource;

/**
 * Saves the result of every measured test and writes the report after the last test. Problems with
 * the report are logged and never fail a test.
 */
// JUnit 5.12 closes only CloseableResource. Its replacement, AutoCloseable, requires 5.13.
@SuppressWarnings("deprecation")
final class ReportCollector implements CloseableResource {

  private static final Logger LOGGER = System.getLogger(ReportCollector.class.getName());
  private static final Pattern INVOCATION = Pattern.compile("invocation:#(\\d+)]");
  private static final Map<String, String> LIBRARIES =
      Map.of(
          "hibernate", "org.hibernate.Version",
          "junit", "org.junit.jupiter.api.Test",
          "queryslope", "me.batuhan.queryslope.core.QuerySlope",
          "spring-boot", "org.springframework.boot.SpringBootVersion");

  private final boolean enabled;
  private final Optional<Path> configuredDirectory;
  private final String module;
  private final Map<Path, ResultStore> stores = new ConcurrentHashMap<>();

  private ReportCollector(ExtensionContext context) {
    enabled =
        context
            .getConfigurationParameter("queryslope.report.enabled")
            .map(value -> !value.equalsIgnoreCase("false"))
            .orElse(true);
    configuredDirectory =
        context.getConfigurationParameter("queryslope.report.directory").map(Path::of);
    module = context.getConfigurationParameter("queryslope.module").orElse("");
  }

  static ReportCollector of(ExtensionContext context) {
    ExtensionContext root = context.getRoot();
    return TestMeasurements.shared(root, ReportCollector.class, () -> new ReportCollector(root));
  }

  void save(ExtensionContext context, Function<TestReportBuilder, TestReport> result) {
    if (!enabled) {
      return;
    }
    Class<?> testClass = context.getRequiredTestClass();
    Optional<Path> directory =
        configuredDirectory.or(() -> ReportDirectory.forTestClass(testClass));
    if (directory.isEmpty()) {
      LOGGER.log(
          Level.DEBUG, "No build directory found. Set queryslope.report.directory for a report.");
      return;
    }
    try {
      stores
          .computeIfAbsent(directory.get().toAbsolutePath().normalize(), ResultStore::new)
          .save(
              result.apply(TestReportBuilder.forTest(module, testId(context))),
              environment(testClass.getClassLoader()));
    } catch (IOException | RuntimeException e) {
      LOGGER.log(Level.WARNING, "Failed to save the query report of a test", e);
    }
  }

  @Override
  public void close() {
    stores.forEach((directory, store) -> {
      try {
        QueryReport report = store.writeReport();
        System.out.println(
            "QuerySlope report with "
                + report.tests().size()
                + (report.tests().size() == 1 ? " test: " : " tests: ")
                + directory.resolve("report.html"));
      } catch (IOException | RuntimeException e) {
        LOGGER.log(Level.WARNING, "Failed to write the query report", e);
      }
    });
  }

  /**
   * Identifies a test by class, method and parameter types. Invocations are numbered, because their
   * display names may contain argument values.
   */
  static String testId(ExtensionContext context) {
    String parameters =
        Stream.of(context.getRequiredTestMethod().getParameterTypes())
            .map(Class::getTypeName)
            .collect(Collectors.joining(","));
    StringBuilder id =
        new StringBuilder(context.getRequiredTestClass().getName())
            .append('#')
            .append(context.getRequiredTestMethod().getName())
            .append('(')
            .append(parameters)
            .append(')');
    Matcher invocations = INVOCATION.matcher(context.getUniqueId());
    while (invocations.find()) {
      id.append('[').append(invocations.group(1)).append(']');
    }
    return id.toString();
  }

  private static SortedMap<String, List<String>> environment(ClassLoader classLoader) {
    SortedMap<String, List<String>> versions = new TreeMap<>();
    versions.put("java", List.of(System.getProperty("java.version")));
    LIBRARIES.forEach((name, className) -> {
      try {
        String version =
            Class.forName(className, false, classLoader).getPackage().getImplementationVersion();
        if (version != null) {
          versions.put(name, List.of(version));
        }
      } catch (ClassNotFoundException | LinkageError e) {
        // The test does not use this library.
      }
    });
    return versions;
  }
}
