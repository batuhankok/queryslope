package me.batuhan.queryslope.reporter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.reporter.TestReport.Counts;
import me.batuhan.queryslope.reporter.TestReport.Kind;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import me.batuhan.queryslope.reporter.TestReport.Sample;
import me.batuhan.queryslope.reporter.TestReport.Statement;

/**
 * Compares the number of queries in two reports.
 *
 * <p>Tests are matched by {@link TestReport#key()} and samples by dataset size. A test regressed if
 * a sample executes more queries than in the baseline, or if it has more N+1 queries. A test is
 * inconclusive if it is missing, failed, changed its kind, database or sizes, or has an incomplete
 * measurement. Timings are never compared.
 *
 * <p>Changed limits, library versions and statement texts are mentioned but do not influence the
 * result. Statement texts change with the version of an object-relational mapper, for example.
 *
 * @param verdict the result of all tests. A regression takes precedence over inconclusive tests
 * @param notes differences between the environments
 * @param tests the compared tests ordered by key
 * @since 1.0.0
 */
public record ReportComparison(Verdict verdict, List<String> notes, List<TestComparison> tests) {

  /** The result for one test. */
  public enum Result {
    UNCHANGED,
    IMPROVED,
    REGRESSED,
    INCONCLUSIVE,
    /** The test is not part of the baseline. */
    ADDED
  }

  /**
   * The comparison of one test.
   *
   * @param key the test
   * @param result the result
   * @param reasons explains the result, one sentence each
   * @param notes differences that did not influence the result
   * @param samples the query counts that could be compared
   * @param statements the statements whose executions changed most for the largest compared size
   */
  public record TestComparison(
      String key,
      Result result,
      List<String> reasons,
      List<String> notes,
      List<Change> samples,
      List<Change> statements) {

    public TestComparison {
      reasons = List.copyOf(reasons);
      notes = List.copyOf(notes);
      samples = List.copyOf(samples);
      statements = List.copyOf(statements);
    }
  }

  /**
   * A changed or unchanged count.
   *
   * @param label the sample or statement
   * @param before the executions in the baseline
   * @param after the executions in the current report
   */
  public record Change(String label, long before, long after) {}

  private static final int MAX_STATEMENTS = 5;

  public ReportComparison {
    notes = List.copyOf(notes);
    tests = List.copyOf(tests);
  }

  /** Compares a report with a baseline, which may also be an earlier report. */
  public static ReportComparison compare(QueryReport baseline, QueryReport current) {
    SortedMap<String, TestReport> currentTests = new TreeMap<>();
    current.tests().forEach(test -> currentTests.put(test.key(), test));
    List<TestComparison> tests = new ArrayList<>();
    for (TestReport before : baseline.tests()) {
      TestReport after = currentTests.remove(before.key());
      tests.add(after == null ? missing(before) : new TestComparator(before, after).compare());
    }
    for (TestReport added : currentTests.values()) {
      tests.add(
          new TestComparison(
              added.key(),
              Result.ADDED,
              List.of("The test is not part of the baseline."),
              List.of(),
              List.of(),
              List.of()));
    }
    tests.sort(Comparator.comparing(TestComparison::key));
    return new ReportComparison(
        verdict(baseline, tests), environmentNotes(baseline, current), tests);
  }

  public long count(Result result) {
    return tests.stream().filter(test -> test.result() == result).count();
  }

  private static Verdict verdict(QueryReport baseline, List<TestComparison> tests) {
    if (tests.stream().anyMatch(test -> test.result() == Result.REGRESSED)) {
      return Verdict.REGRESSION;
    }
    // Comparing with nothing must not look like success.
    return baseline.tests().isEmpty()
            || tests.stream().anyMatch(test -> test.result() == Result.INCONCLUSIVE)
        ? Verdict.INCONCLUSIVE
        : Verdict.PASS;
  }

  private static List<String> environmentNotes(QueryReport baseline, QueryReport current) {
    SortedMap<String, List<String>> names = new TreeMap<>(baseline.environment());
    names.putAll(current.environment());
    List<String> notes = new ArrayList<>();
    for (String name : names.keySet()) {
      String before = describeVersions(baseline.environment().get(name));
      String after = describeVersions(current.environment().get(name));
      if (!before.equals(after)) {
        notes.add("The version of " + name + " changed from " + before + " to " + after + ".");
      }
    }
    return notes;
  }

  private static String describeVersions(List<String> versions) {
    return versions == null || versions.isEmpty() ? "none" : String.join(", ", versions);
  }

  private static TestComparison missing(TestReport test) {
    return new TestComparison(
        test.key(),
        Result.INCONCLUSIVE,
        List.of("The test is missing in the current report."),
        List.of(),
        List.of(),
        List.of());
  }

  /** Compares two results of the same test. */
  private static final class TestComparator {

    private final TestReport before;
    private final TestReport after;
    private final List<String> regressions = new ArrayList<>();
    private final List<String> improvements = new ArrayList<>();
    private final List<String> obstacles = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private final List<Change> samples = new ArrayList<>();
    private List<Change> statements = List.of();

    TestComparator(TestReport before, TestReport after) {
      this.before = before;
      this.after = after;
    }

    TestComparison compare() {
      if (before.kind() != after.kind()) {
        obstacles.add(
            "The kind of test changed from " + before.kind() + " to " + after.kind() + ".");
      } else if (ranOnDifferentDatabases()) {
        obstacles.add(
            "The database changed from "
                + String.join(", ", before.databases())
                + " to "
                + String.join(", ", after.databases())
                + ".");
      } else {
        if (after.outcome() != Outcome.PASSED) {
          obstacles.add(
              after.outcome() == Outcome.FAILED ? "The test failed." : "The test was aborted.");
        }
        compareSamples();
        compareStatements();
      }
      if (!before.limits().equals(after.limits()) || !before.policy().equals(after.policy())) {
        notes.add("The limits or policies of the test changed.");
      }
      List<String> reasons = new ArrayList<>(regressions);
      reasons.addAll(obstacles);
      reasons.addAll(improvements);
      return new TestComparison(before.key(), result(), reasons, notes, samples, statements);
    }

    /** The database of a test without queries is unknown. */
    private boolean ranOnDifferentDatabases() {
      return !before.databases().isEmpty()
          && !after.databases().isEmpty()
          && !before.databases().equals(after.databases());
    }

    private Result result() {
      if (!regressions.isEmpty()) {
        return Result.REGRESSED;
      }
      if (!obstacles.isEmpty()) {
        return Result.INCONCLUSIVE;
      }
      return improvements.isEmpty() ? Result.UNCHANGED : Result.IMPROVED;
    }

    private void compareSamples() {
      Map<String, Sample> baselineSamples = samplesByLabel(before);
      Map<String, Sample> currentSamples = samplesByLabel(after);
      baselineSamples.forEach((label, sample) -> {
        Sample current = currentSamples.get(label);
        if (current == null) {
          obstacles.add(label + " is missing in the current report.");
        } else if (!isUsable(sample) || !isUsable(current)) {
          obstacles.add(label + " has no complete measurement.");
        } else {
          compareCounts(label, sample.counts().orElseThrow(), current.counts().orElseThrow());
        }
      });
      currentSamples.keySet().stream()
          .filter(label -> !baselineSamples.containsKey(label))
          .forEach(label -> {
            if (after.kind() == Kind.SCALING) {
              notes.add(label + " is not part of the baseline.");
            } else {
              // Without a size, later measurements may no longer correspond to each other.
              obstacles.add(label + " is not part of the baseline.");
            }
          });
    }

    private void compareCounts(String label, Counts baseline, Counts current) {
      samples.add(new Change(label, baseline.executions(), current.executions()));
      String change = " from " + baseline.executions() + " to " + current.executions() + ".";
      if (current.executions() > baseline.executions()) {
        regressions.add(label + ": the number of queries increased" + change);
      } else if (current.executions() < baseline.executions()) {
        improvements.add(label + ": the number of queries decreased" + change);
      }
    }

    private void compareStatements() {
      long nPlusOneBefore = before.statements().stream().filter(Statement::nPlusOne).count();
      long nPlusOneAfter = after.statements().stream().filter(Statement::nPlusOne).count();
      if (nPlusOneAfter > nPlusOneBefore) {
        regressions.add(
            "The number of N+1 queries increased from "
                + nPlusOneBefore
                + " to "
                + nPlusOneAfter
                + ".");
      }
      if (samples.isEmpty()) {
        return;
      }
      String label = samples.get(samples.size() - 1).label();
      Map<String, Long> baseline = executionsByStatement(before, label);
      Map<String, Long> current = executionsByStatement(after, label);
      Map<String, Change> changes = new LinkedHashMap<>();
      current.forEach((text, count) ->
          changes.put(text, new Change(text, baseline.getOrDefault(text, 0L), count)));
      baseline.forEach((text, count) -> changes.putIfAbsent(text, new Change(text, count, 0)));
      statements =
          changes.values().stream()
              .filter(change -> change.before() != change.after())
              .sorted(
                  Comparator.comparingLong((Change change) -> change.before() - change.after())
                      .thenComparing(Change::label))
              .limit(MAX_STATEMENTS)
              .toList();
    }

    private static Map<String, Long> executionsByStatement(TestReport test, String sampleLabel) {
      int index = List.copyOf(samplesByLabel(test).keySet()).indexOf(sampleLabel);
      Map<String, Long> result = new HashMap<>();
      test.statements()
          .forEach(statement ->
              result.merge(statement.label(), statement.executions().get(index), Long::sum));
      return result;
    }

    private static Map<String, Sample> samplesByLabel(TestReport test) {
      Map<String, Sample> result = new LinkedHashMap<>();
      for (Sample sample : test.samples()) {
        result.put(
            sample.size().isPresent()
                ? "Size " + sample.size().getAsInt()
                : "Measurement " + (result.size() + 1),
            sample);
      }
      return result;
    }

    private static boolean isUsable(Sample sample) {
      return sample.status() == Status.MEASURED
          && sample.counts().map(Counts::complete).orElse(false);
    }
  }

  Map<String, Object> toMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("verdict", verdict.name());
    map.put("notes", notes);
    map.put("tests", tests.stream().map(ReportComparison::toMap).toList());
    return map;
  }

  private static Map<String, Object> toMap(TestComparison test) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("key", test.key());
    map.put("result", test.result().name());
    map.put("reasons", test.reasons());
    map.put("notes", test.notes());
    map.put("samples", test.samples().stream().map(ReportComparison::toMap).toList());
    map.put("statements", test.statements().stream().map(ReportComparison::toMap).toList());
    return map;
  }

  private static Map<String, Object> toMap(Change change) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("label", change.label());
    map.put("before", change.before());
    map.put("after", change.after());
    return map;
  }
}
