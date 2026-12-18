package me.batuhan.queryslope.reporter;

import java.util.Optional;
import me.batuhan.queryslope.ui.StandalonePage;

/** Renders the offline page. */
final class HtmlReport {

  private HtmlReport() {}

  static String render(QueryReport report, Optional<ReportComparison> comparison) {
    return StandalonePage.render(Json.write(DashboardData.of(report, comparison)));
  }
}
