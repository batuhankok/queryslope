package me.batuhan.queryslope.gradle;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;

/**
 * Configures the tasks of the plugin.
 *
 * @since 1.0.0
 */
public interface QuerySlopeExtension {

  /** The report of the test run. Defaults to {@code build/queryslope/report.json}. */
  RegularFileProperty getReportFile();

  /** The reviewed baseline. Defaults to {@code .queryslope/baseline.json}. */
  RegularFileProperty getBaselineFile();

  /**
   * The directory for the output of {@code queryslopeReport}. Defaults to {@code build/queryslope}.
   */
  DirectoryProperty getOutputDirectory();

  /** The port on the local machine, or 0 for any free port. Defaults to 8000. */
  Property<Integer> getPort();

  /** The path of the dashboard. Defaults to {@code /queryslope}. */
  Property<String> getDashboardPath();
}
