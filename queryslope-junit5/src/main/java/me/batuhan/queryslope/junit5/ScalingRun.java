package me.batuhan.queryslope.junit5;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import me.batuhan.queryslope.analysis.ScalingAnalysis;
import me.batuhan.queryslope.analysis.ScalingPolicy;
import me.batuhan.queryslope.analysis.ScalingSample;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.reporter.TestReport;
import me.batuhan.queryslope.reporter.TestReportBuilder;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Store.CloseableResource;

/** Collects the samples of one scaling test, which may arrive concurrently and in any order. */
// JUnit 5.12 closes only CloseableResource. Its replacement, AutoCloseable, requires 5.13.
@SuppressWarnings("deprecation")
final class ScalingRun implements CloseableResource {

  private final ExtensionContext context;
  private final String name;
  private final int[] sizes;
  private final ScalingPolicy policy;
  private final Map<Integer, ScalingSample> samples = new ConcurrentHashMap<>();
  private final SortedMap<Integer, Throwable> failures = new ConcurrentSkipListMap<>();
  private final SortedMap<Integer, List<String>> violations = new ConcurrentSkipListMap<>();

  ScalingRun(ExtensionContext context, String name, int[] sizes, ScalingPolicy policy) {
    this.context = context;
    this.name = name;
    this.sizes = sizes;
    this.policy = policy;
  }

  void add(ScalingSample sample) {
    samples.put(sample.size(), sample);
  }

  void addFailure(int size, Throwable failure) {
    failures.put(size, failure);
  }

  /** Limits such as {@link MaxQueries} also apply to the measurement of each size. */
  void addViolations(int size, List<String> descriptions) {
    violations.put(size, descriptions.stream().map(text -> "Size " + size + ": " + text).toList());
  }

  @Override
  public void close() {
    List<ScalingSample> all = new ArrayList<>();
    for (int size : sizes) {
      all.add(samples.getOrDefault(size, ScalingSample.missing(size, Status.NOT_RUN)));
    }
    ScalingAnalysis analysis = ScalingAnalysis.of(all, policy);
    ReportCollector.of(context).save(context, report -> describe(report, analysis));
    if (Arrays.stream(sizes).allMatch(size -> isAborted(samples.get(size)))) {
      return;
    }
    analysis.verify(name);
  }

  private TestReport describe(TestReportBuilder report, ScalingAnalysis analysis) {
    if (!failures.isEmpty()) {
      report.failed(failures.get(failures.firstKey()));
    }
    violations.values().forEach(report::violated);
    return report.limits(TestMeasurements.expectations(context)).scaling(analysis, policy);
  }

  private static boolean isAborted(ScalingSample sample) {
    return sample != null && sample.status() == Status.ABORTED;
  }
}
