package me.batuhan.queryslope.junit5;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import me.batuhan.queryslope.analysis.QueryExpectations;
import me.batuhan.queryslope.analysis.QueryLimitError;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.reporter.TestReport;
import me.batuhan.queryslope.reporter.TestReportBuilder;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.opentest4j.TestAbortedException;

/** The measurements of one invocation of a test method. */
final class TestResult {

  private final List<Measurement> scopeMeasurements = new CopyOnWriteArrayList<>();
  private volatile Measurement bodyMeasurement;

  static TestResult of(ExtensionContext context) {
    return TestMeasurements.shared(context, TestResult.class, TestResult::new);
  }

  void addScopeMeasurement(Measurement measurement) {
    scopeMeasurements.add(measurement);
  }

  void setBodyMeasurement(Measurement measurement) {
    bodyMeasurement = measurement;
  }

  /** Saves the result unless the test measured nothing. Must run after the last teardown method. */
  static void save(ExtensionContext context) {
    QueryExpectations expectations = TestMeasurements.expectations(context);
    Optional<Throwable> failure = context.getExecutionException();
    TestResult result = TestMeasurements.store(context).get(TestResult.class, TestResult.class);
    if (expectations.isEmpty()
        && (result == null || (result.scopeMeasurements.isEmpty() && failure.isEmpty()))) {
      return;
    }
    List<Measurement> measurements = result == null ? List.of() : result.measurements();
    ReportCollector.of(context)
        .save(context, report -> describe(report.limits(expectations), failure, measurements));
  }

  /** Limits apply to the whole method, so measurements of its parts would be confusing. */
  private List<Measurement> measurements() {
    return bodyMeasurement == null ? scopeMeasurements : List.of(bodyMeasurement);
  }

  private static TestReport describe(
      TestReportBuilder report, Optional<Throwable> failure, List<Measurement> measurements) {
    failure.ifPresent(exception -> {
      if (exception instanceof QueryLimitError error) {
        report.violated(error.violations());
      } else if (exception instanceof TestAbortedException) {
        report.aborted();
      } else {
        report.failed(exception);
      }
    });
    return report.measured(measurements);
  }
}
