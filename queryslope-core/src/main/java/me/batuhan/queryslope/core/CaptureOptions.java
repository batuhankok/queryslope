package me.batuhan.queryslope.core;

import java.util.List;
import java.util.Objects;

/**
 * Configures what a capture records.
 *
 * @param limits the memory bounds
 * @param applicationPackages the packages searched for {@linkplain CallSite call sites}, including
 *     their subpackages. Call sites are not recorded when the list is empty
 * @since 1.0.0
 */
public record CaptureOptions(CaptureLimits limits, List<String> applicationPackages) {

  /** Uses {@link CaptureLimits#DEFAULT} and does not record call sites. */
  public static final CaptureOptions DEFAULT = new CaptureOptions(CaptureLimits.DEFAULT, List.of());

  public CaptureOptions {
    Objects.requireNonNull(limits, "limits");
    applicationPackages = List.copyOf(applicationPackages);
  }

  public CaptureOptions withLimits(CaptureLimits newLimits) {
    return new CaptureOptions(newLimits, applicationPackages);
  }

  /**
   * Records which application code executed each statement. This walks the stack once per
   * execution, up to {@link CaptureLimits#maxExecutionDetails()} times, and adds to the elapsed
   * time of the measurement.
   */
  public CaptureOptions withCallSitesIn(String... packages) {
    return new CaptureOptions(limits, List.of(packages));
  }
}
