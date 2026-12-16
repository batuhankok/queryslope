package me.batuhan.queryslope.analysis;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import me.batuhan.queryslope.core.CallSite;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.ShapeStatistics;

/** Renders measurements for assertion messages. */
final class MeasurementFormatter {

  private static final int MAX_STATEMENTS = 10;

  private MeasurementFormatter() {}

  static String describe(Measurement measurement) {
    List<ShapeStatistics> shapes = measurement.shapes();
    if (shapes.isEmpty()) {
      return "No queries recorded.";
    }
    String statements =
        shapes.stream()
            .sorted(Comparator.comparingLong(ShapeStatistics::executions).reversed())
            .limit(MAX_STATEMENTS)
            .map(shape ->
                "  "
                    + shape.executions()
                    + " x "
                    + shape.shape()
                    + describeCallSites(shape.callSites()))
            .collect(Collectors.joining("\n"));
    int hidden = shapes.size() - MAX_STATEMENTS;
    return "Recorded queries:\n"
        + statements
        + (hidden > 0 ? "\n  and " + hidden + " more statement shapes" : "");
  }

  static String describeCallSites(List<CallSite> callSites) {
    return callSites.stream()
        .map(callSite -> "\n      at " + callSite)
        .collect(Collectors.joining());
  }
}
