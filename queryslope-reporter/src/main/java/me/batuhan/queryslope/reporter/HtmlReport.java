package me.batuhan.queryslope.reporter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import me.batuhan.queryslope.ui.StandalonePage;

/** Renders the offline page. */
final class HtmlReport {

  private HtmlReport() {}

  static String render(QueryReport report, Optional<ReportComparison> comparison) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("report", ReportJson.toMap(report));
    comparison.ifPresent(value -> data.put("comparison", value.toMap()));
    return StandalonePage.render(Json.write(data));
  }
}
