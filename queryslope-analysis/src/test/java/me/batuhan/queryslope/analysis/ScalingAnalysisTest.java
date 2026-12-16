package me.batuhan.queryslope.analysis;

import static me.batuhan.queryslope.analysis.Queries.ALL_ORDERS;
import static me.batuhan.queryslope.analysis.Queries.CUSTOMERS_BY_IDS;
import static me.batuhan.queryslope.analysis.Queries.CUSTOMER_BY_ID;
import static me.batuhan.queryslope.analysis.Queries.execute;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.IntConsumer;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.core.QuerySlope;
import org.junit.jupiter.api.Test;

class ScalingAnalysisTest {

  private static List<ScalingSample> samples(IntConsumer work, int... sizes) {
    List<ScalingSample> samples = new ArrayList<>();
    for (int size : sizes) {
      samples.add(ScalingSample.measured(size, QuerySlope.measure(() -> work.accept(size))));
    }
    return samples;
  }

  private static ScalingAnalysis analyze(IntConsumer work, int... sizes) {
    return ScalingAnalysis.of(samples(work, sizes), ScalingPolicy.DEFAULT);
  }

  private static void loadCustomerPerOrder(int orders) {
    execute(ALL_ORDERS);
    for (int id = 0; id < orders; id++) {
      execute(CUSTOMER_BY_ID, id);
    }
  }

  private static ScalingPolicy maxRatio(double ratio) {
    return new ScalingPolicy(false, false, OptionalDouble.of(ratio));
  }

  @Test
  void shouldReportAnNPlusOneQuery() {
    ScalingAnalysis analysis = analyze(ScalingAnalysisTest::loadCustomerPerOrder, 1, 10, 100);

    assertThat(analysis.total().growth()).isEqualTo(Growth.LINEAR);
    assertThat(analysis.shapes()).extracting(ShapeGrowth::nPlusOne).containsExactly(true, false);
    assertThat(analysis.violations()).containsExactly("1 query repeats for each record (N+1).");
    assertThatThrownBy(() -> analysis.verify("OrderService.findAll"))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Query scaling check failed for OrderService.findAll")
        .hasMessageContaining("N+1 query: select name from customers where id = ?")
        .hasMessageContaining("executions by size: 1=1, 10=10, 100=100");
  }

  @Test
  void shouldAcceptAConstantNumberOfQueries() {
    ScalingAnalysis analysis = analyze(size -> execute(ALL_ORDERS), 1, 10, 100);

    assertThat(analysis.total().growth()).isEqualTo(Growth.CONSTANT);
    assertThat(analysis.violations()).isEmpty();
  }

  @Test
  void shouldAcceptBatchFetching() {
    ScalingAnalysis analysis =
        analyze(
            size -> {
              execute(ALL_ORDERS);
              for (int first = 0; first < size; first += 10) {
                execute(CUSTOMERS_BY_IDS, first, first + 1);
              }
            },
            1,
            10,
            100,
            1000);

    assertThat(analysis.total().growth()).isEqualTo(Growth.BATCHED);
    assertThat(analysis.violations()).isEmpty();
  }

  @Test
  void shouldReportLookupsForAFractionOfTheRecords() {
    ScalingAnalysis analysis =
        analyze(
            size -> {
              execute(ALL_ORDERS);
              for (int id = 0; id < size; id += 4) {
                execute(CUSTOMER_BY_ID, id);
              }
            },
            4,
            40,
            400);

    assertThat(analysis.total().growth()).isEqualTo(Growth.BATCHED);
    assertThat(analysis.violations()).containsExactly("1 query repeats for each record (N+1).");
  }

  @Test
  void shouldReportGrowthOfUnreadableStatements() {
    ScalingAnalysis analysis =
        analyze(
            size -> {
              execute(ALL_ORDERS);
              for (int id = 0; id < size; id++) {
                execute("select name from customers where name = 'unterminated");
              }
            },
            1,
            10,
            100);

    assertThat(analysis.violations())
        .containsExactly(
            "Statements whose text was omitted grow with each record, so an N+1 query cannot be"
                + " ruled out.");
    assertThat(analysis.describe()).doesNotContain("unterminated");
  }

  @Test
  void shouldNotCallRepeatedWritesNPlusOne() {
    ScalingAnalysis analysis =
        analyze(
            size -> {
              for (int id = 0; id < size; id++) {
                execute("insert into orders values (?)", id);
              }
            },
            1,
            10,
            100);

    assertThat(analysis.total().growth()).isEqualTo(Growth.LINEAR);
    assertThat(analysis.violations()).isEmpty();
  }

  @Test
  void shouldNotDrawConclusionsFromSharedRelatedRecords() {
    ScalingAnalysis analysis =
        analyze(size -> loadCustomerPerOrder(Math.min(size, 5)), 1, 10, 100, 1000);

    assertThat(analysis.violations())
        .singleElement()
        .asString()
        .contains("inconclusive", "distinct related records");
  }

  @Test
  void shouldNotDependOnTheOrderOfSamples() {
    List<ScalingSample> samples = samples(ScalingAnalysisTest::loadCustomerPerOrder, 1, 10, 100);
    ScalingAnalysis ordered = ScalingAnalysis.of(samples, ScalingPolicy.DEFAULT);
    Collections.reverse(samples);
    ScalingAnalysis reversed = ScalingAnalysis.of(samples, ScalingPolicy.DEFAULT);

    assertThat(reversed.describe()).isEqualTo(ordered.describe());
    assertThat(reversed.violations()).isEqualTo(ordered.violations());
  }

  @Test
  void shouldReportMissingSamples() {
    List<ScalingSample> samples = samples(size -> execute(ALL_ORDERS), 1, 10, 100);
    samples.add(ScalingSample.missing(1000, Status.NOT_MEASURED));
    samples.add(ScalingSample.missing(2000, Status.FAILED));
    samples.add(ScalingSample.missing(3000, Status.NOT_RUN));

    ScalingAnalysis analysis =
        ScalingAnalysis.of(samples, new ScalingPolicy(true, false, OptionalDouble.empty()));

    assertThat(analysis.violations())
        .containsExactly(
            "Size 1000: the test did not measure anything.",
            "Size 2000: the test failed.",
            "Size 3000: the test did not run.");
  }

  @Test
  void shouldTreatAbortedSamplesAsInconclusive() {
    List<ScalingSample> samples = samples(size -> execute(ALL_ORDERS), 1, 10, 100);
    samples.add(ScalingSample.missing(1000, Status.ABORTED));

    assertThat(ScalingAnalysis.of(samples, ScalingPolicy.DEFAULT).violations())
        .containsExactly("The growth is inconclusive. Not every requested size was measured.");
  }

  @Test
  void shouldRejectRunsWithoutAnyQuery() {
    assertThat(analyze(size -> {}, 1, 10, 100).violations())
        .containsExactly("No queries recorded for any size.");
  }

  @Test
  void shouldLimitTheGrowthRatio() {
    List<ScalingSample> samples = samples(ScalingAnalysisTest::loadCustomerPerOrder, 1, 10);

    assertThat(ScalingAnalysis.of(samples, maxRatio(5.5)).violations()).isEmpty();
    assertThat(ScalingAnalysis.of(samples, maxRatio(5)).violations())
        .containsExactly(
            "Expected the query count to grow at most 5.0 times but it grew from 2 to 11.");
  }

  @Test
  void shouldTreatGrowthFromZeroAsUnlimited() {
    List<ScalingSample> samples =
        samples(
            size -> {
              if (size > 1) {
                execute(ALL_ORDERS);
              }
            },
            1,
            10);

    assertThat(ScalingAnalysis.of(samples, maxRatio(1_000)).violations()).hasSize(1);
  }

  @Test
  void shouldRejectInvalidInput() {
    List<ScalingSample> samples = samples(size -> {}, 1, 1);

    assertThatIllegalArgumentException()
        .isThrownBy(() -> ScalingAnalysis.of(samples, ScalingPolicy.DEFAULT));
    assertThatIllegalArgumentException().isThrownBy(() -> maxRatio(Double.NaN));
    assertThatIllegalArgumentException().isThrownBy(() -> maxRatio(0.5));
  }
}
