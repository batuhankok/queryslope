package me.batuhan.queryslope.server;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * What a server shows.
 *
 * @param requests the recorded requests of a running application
 * @param report the report files
 * @param settings the effective settings by name, which are shown for information. They must not
 *     contain credentials
 * @since 1.0.0
 */
public record DashboardContent(
    Optional<RequestHistory> requests,
    Optional<ReportFiles> report,
    SortedMap<String, String> settings) {

  /**
   * The files of a report. They are read again for every request, so a page shows the latest
   * results after it was reloaded.
   *
   * @param report a {@code report.json} file
   * @param baseline a baseline or an earlier report
   */
  public record ReportFiles(Path report, Optional<Path> baseline) {

    public ReportFiles {
      Objects.requireNonNull(report, "report");
      Objects.requireNonNull(baseline, "baseline");
    }
  }

  public DashboardContent {
    Objects.requireNonNull(requests, "requests");
    Objects.requireNonNull(report, "report");
    settings = Collections.unmodifiableSortedMap(new TreeMap<>(settings));
  }

  /** Shows a report and, if there is a baseline, their comparison. */
  public static DashboardContent ofReport(Path report, Optional<Path> baseline) {
    return new DashboardContent(
        Optional.empty(), Optional.of(new ReportFiles(report, baseline)), new TreeMap<>());
  }
}
