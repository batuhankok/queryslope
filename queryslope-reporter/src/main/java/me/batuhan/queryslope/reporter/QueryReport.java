package me.batuhan.queryslope.reporter;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The results of a test run, or a reviewed baseline.
 *
 * @param generatedAt when the report was written, or empty in a baseline
 * @param environment the versions of the runtime and of known libraries. Several versions occur if
 *     the results come from different modules
 * @param tests the results ordered by {@link TestReport#key()}
 * @since 1.0.0
 */
public record QueryReport(
    Optional<Instant> generatedAt,
    SortedMap<String, List<String>> environment,
    List<TestReport> tests) {

  /**
   * Orders the tests.
   *
   * @throws IllegalArgumentException if two tests have the same key
   */
  public QueryReport {
    environment = Collections.unmodifiableSortedMap(new TreeMap<>(environment));
    SortedMap<String, TestReport> byKey = new TreeMap<>();
    for (TestReport test : tests) {
      if (byKey.put(test.key(), test) != null) {
        throw new IllegalArgumentException(
            "The test "
                + test.key()
                + " occurs more than once. Set queryslope.module to tell modules apart.");
      }
    }
    tests = List.copyOf(byKey.values());
  }

  /**
   * Combines reports, for example those of several modules.
   *
   * @throws IllegalArgumentException if two reports contain the same test
   */
  public static QueryReport merge(Collection<QueryReport> reports, Instant generatedAt) {
    SortedMap<String, SortedSet<String>> versions = new TreeMap<>();
    for (QueryReport report : reports) {
      report.environment.forEach(
          (name, values) -> versions.computeIfAbsent(name, key -> new TreeSet<>()).addAll(values));
    }
    SortedMap<String, List<String>> environment = new TreeMap<>();
    for (Map.Entry<String, SortedSet<String>> entry : versions.entrySet()) {
      environment.put(entry.getKey(), List.copyOf(entry.getValue()));
    }
    return new QueryReport(
        Optional.of(generatedAt),
        environment,
        reports.stream().flatMap(report -> report.tests.stream()).toList());
  }

  /** Removes everything that differs between two runs of the same code, such as timings. */
  public QueryReport toBaseline() {
    return new QueryReport(
        Optional.empty(),
        environment,
        tests.stream().map(TestReport::withoutVolatileDetails).toList());
  }

  public boolean isBaseline() {
    return generatedAt.isEmpty();
  }
}
