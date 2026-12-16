package me.batuhan.queryslope.junit5;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import me.batuhan.queryslope.analysis.ScalingAnalysis;
import me.batuhan.queryslope.analysis.ScalingPolicy;
import me.batuhan.queryslope.analysis.ScalingSample;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import org.junit.jupiter.api.extension.ExtensionContext.Store.CloseableResource;

/** Collects the samples of one scaling test, which may arrive concurrently and in any order. */
// JUnit 5.12 closes only CloseableResource. Its replacement, AutoCloseable, requires 5.13.
@SuppressWarnings("deprecation")
final class ScalingRun implements CloseableResource {

  private final String name;
  private final int[] sizes;
  private final ScalingPolicy policy;
  private final Map<Integer, ScalingSample> samples = new ConcurrentHashMap<>();

  ScalingRun(String name, int[] sizes, ScalingPolicy policy) {
    this.name = name;
    this.sizes = sizes;
    this.policy = policy;
  }

  void add(ScalingSample sample) {
    samples.put(sample.size(), sample);
  }

  @Override
  public void close() {
    List<ScalingSample> all = new ArrayList<>();
    for (int size : sizes) {
      all.add(samples.getOrDefault(size, ScalingSample.missing(size, Status.NOT_RUN)));
    }
    if (Arrays.stream(sizes).allMatch(size -> isAborted(samples.get(size)))) {
      return;
    }
    ScalingAnalysis.of(all, policy).verify(name);
  }

  private static boolean isAborted(ScalingSample sample) {
    return sample != null && sample.status() == Status.ABORTED;
  }
}
