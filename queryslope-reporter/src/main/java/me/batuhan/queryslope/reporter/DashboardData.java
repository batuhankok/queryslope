package me.batuhan.queryslope.reporter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Prepares reports for the browser interface. The result can be rendered with {@link Json#write}.
 *
 * <p>This class is shared by the modules of QuerySlope and is not intended for applications.
 *
 * @since 1.0.0
 */
public final class DashboardData {

  private DashboardData() {}

  /** Combines a report and an optional comparison with its baseline. */
  public static Map<String, Object> of(QueryReport report, Optional<ReportComparison> comparison) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("report", ReportJson.toMap(report));
    comparison.ifPresent(value -> data.put("comparison", value.toMap()));
    return data;
  }

  /**
   * Loads a report and compares it with a baseline if there is one. Files that cannot be loaded are
   * described by the members {@code reportError} and {@code comparisonError}.
   */
  public static Map<String, Object> load(Path report, Optional<Path> baseline) {
    QueryReport current;
    try {
      current = ReportOperations.read(report);
    } catch (IOException e) {
      return new LinkedHashMap<>(Map.of("reportError", ReportOperations.describe(e)));
    }
    if (baseline.isEmpty()) {
      return of(current, Optional.empty());
    }
    try {
      QueryReport before = ReportOperations.read(baseline.get());
      return of(current, Optional.of(ReportComparison.compare(before, current)));
    } catch (IOException e) {
      Map<String, Object> data = of(current, Optional.empty());
      data.put("comparisonError", ReportOperations.describe(e));
      return data;
    }
  }
}
