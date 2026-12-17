package me.batuhan.queryslope.junit5;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import me.batuhan.queryslope.analysis.Growth;
import me.batuhan.queryslope.analysis.QuerySlopeAssertions;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.reporter.QueryReport;
import me.batuhan.queryslope.reporter.ReportJson;
import me.batuhan.queryslope.reporter.TestReport;
import me.batuhan.queryslope.reporter.TestReport.Kind;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TestReportingTest {

  @ExtendWith(QuerySlopeExtension.class)
  static class CustomerTests {

    private final ShopDatabase database = new ShopDatabase();

    @Test
    @MaxQueries(2)
    void staysWithinLimits() {
      database.findEachCustomer(2);
    }

    @Test
    @MaxQueries(2)
    void exceedsLimit() {
      database.findEachCustomer(3);
    }

    @Test
    @MaxQueries(2)
    void failsForAnotherReason() {
      throw new IllegalStateException("secret-value");
    }

    @Test
    @MaxQueries(2)
    void isAborted() {
      Assumptions.abort("secret-value");
    }

    @Test
    void measuresTwice(QuerySlopeScope scope) {
      scope.measure(() -> database.findEachCustomer(1));
      scope.measure(() -> database.findEachCustomer(2));
    }

    @Test
    void violatesAnAssertion(QuerySlopeScope scope) {
      QuerySlopeAssertions.assertThat(scope.measure(() -> database.findEachCustomer(2)))
          .hasAtMostQueries(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"secret-value", "other"})
    @MaxQueries(1)
    void acceptsArguments(String name) {
      database.countCustomers();
    }

    @Test
    void measuresNothing() {
      database.countCustomers();
    }

    @QueryScalingTest(sizes = {1, 10, 100})
    void repeatsQuery(int size, QuerySlopeScope scope) {
      scope.measure(() -> database.findEachCustomer(size));
    }

    @MaxQueries(5)
    @QueryScalingTest(
        sizes = {1, 10},
        failOnNPlusOne = false,
        failOnInconclusive = false)
    void exceedsLimitForOneSize(int size, QuerySlopeScope scope) {
      scope.measure(() -> database.findEachCustomer(size));
    }

    @QueryScalingTest(sizes = {1, 10, 100})
    void failsForOneSize(int size, QuerySlopeScope scope) {
      scope.measure(() -> database.countCustomers());
      if (size == 10) {
        throw new IllegalStateException("secret-value");
      }
    }

    @QueryScalingTest(sizes = {1, 10, 100})
    void abortsEverySize(int size, QuerySlopeScope scope) {
      Assumptions.abort();
    }
  }

  @Test
  void shouldReportEveryMeasuredTest(@TempDir Path directory) throws IOException {
    Fixtures.runWithReport(directory, CustomerTests.class)
        .testEvents()
        .assertStatistics(stats -> stats.started(20));

    QueryReport report = ReportJson.read(directory.resolve("report.json"));
    Map<String, TestReport> tests =
        report.tests().stream()
            .collect(
                Collectors.toMap(
                    test -> test.shortName().substring(test.shortName().indexOf('#') + 1),
                    Function.identity()));

    assertThat(report.environment()).containsKey("java");
    assertThat(tests)
        .containsOnlyKeys(
            "staysWithinLimits",
            "exceedsLimit",
            "failsForAnotherReason",
            "isAborted",
            "measuresTwice",
            "violatesAnAssertion",
            "acceptsArguments[1]",
            "acceptsArguments[2]",
            "repeatsQuery",
            "exceedsLimitForOneSize",
            "failsForOneSize",
            "abortsEverySize");
    assertThat(tests.values()).allMatch(test -> test.module().equals("shop"));
    assertThat(tests.get("staysWithinLimits"))
        .returns(Outcome.PASSED, TestReport::outcome)
        .returns(Kind.LIMITS, TestReport::kind)
        .returns(List.of("H2"), TestReport::databases)
        .returns(List.of(), TestReport::violations);
    assertThat(tests.get("exceedsLimit"))
        .returns(Outcome.PASSED, TestReport::outcome)
        .returns(List.of("Expected at most 2 queries but recorded 3."), TestReport::violations);
    assertThat(tests.get("violatesAnAssertion").violations())
        .containsExactly("Expected at most 1 query but recorded 2.");
    assertThat(tests.get("failsForAnotherReason"))
        .returns(Outcome.FAILED, TestReport::outcome)
        .returns(List.of(), TestReport::violations);
    assertThat(tests.get("isAborted").outcome()).isEqualTo(Outcome.ABORTED);
    assertThat(tests.get("abortsEverySize").outcome()).isEqualTo(Outcome.ABORTED);
    assertThat(tests.get("measuresTwice").kind()).isEqualTo(Kind.MEASUREMENT);
    assertThat(executions(tests.get("measuresTwice"))).containsExactly(1L, 2L);
    assertThat(tests.get("repeatsQuery").growth().orElseThrow().type()).isEqualTo(Growth.LINEAR);
    assertThat(executions(tests.get("repeatsQuery"))).containsExactly(1L, 10L, 100L);
    assertThat(tests.get("exceedsLimitForOneSize"))
        .returns(Outcome.PASSED, TestReport::outcome)
        .returns(
            List.of("Size 10: Expected at most 5 queries but recorded 10."),
            TestReport::violations);
    assertThat(tests.get("failsForOneSize").outcome()).isEqualTo(Outcome.FAILED);
    assertThat(tests.get("failsForOneSize").samples())
        .extracting(TestReport.Sample::status)
        .containsExactly(Status.MEASURED, Status.FAILED, Status.MEASURED);
  }

  private static List<Long> executions(TestReport test) {
    return test.samples().stream()
        .map(sample -> sample.counts().orElseThrow().executions())
        .toList();
  }

  @Test
  void shouldNotReportArgumentsOrMessages(@TempDir Path directory) throws IOException {
    Fixtures.runWithReport(directory, CustomerTests.class);

    for (String file :
        List.of("report.json", "report.html", "summary.md", "junit.xml", "queries.csv")) {
      assertThat(directory.resolve(file)).content().doesNotContain("secret-value");
    }
  }

  @Test
  void shouldFindTheBuildDirectory(@TempDir Path project) throws IOException {
    Path maven = Files.createDirectories(project.resolve("target/app/target/test-classes"));
    Files.createFile(project.resolve("target/app/pom.xml"));
    Path gradle = Files.createDirectories(project.resolve("library/build/classes/java/test"));
    Files.createFile(project.resolve("library/build.gradle.kts"));

    assertThat(ReportDirectory.enclosingBuildDirectory(maven))
        .contains(project.resolve("target/app/target"));
    assertThat(ReportDirectory.enclosingBuildDirectory(gradle))
        .contains(project.resolve("library/build"));
    assertThat(ReportDirectory.buildDirectoryOf(project)).isEmpty();
  }

  @Test
  void shouldNotFailTestsIfTheReportCannotBeWritten(@TempDir Path directory) throws IOException {
    Path file = Files.createFile(directory.resolve("occupied"));

    Fixtures.runWithReport(file, QueryScalingTestTest.ConstantCase.class)
        .testEvents()
        .assertStatistics(stats -> stats.started(3).succeeded(3));
  }
}
