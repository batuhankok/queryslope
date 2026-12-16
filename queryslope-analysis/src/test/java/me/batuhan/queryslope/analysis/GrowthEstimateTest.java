package me.batuhan.queryslope.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GrowthEstimateTest {

  private static Map<Integer, Long> counts(String text) {
    Map<Integer, Long> counts = new TreeMap<>();
    for (String pair : text.trim().split(" +")) {
      String[] parts = pair.split("=");
      counts.put(Integer.valueOf(parts[0]), Long.valueOf(parts[1]));
    }
    return counts;
  }

  @ParameterizedTest(name = "{0} is {1}")
  @CsvSource({
    "1=1 10=1 100=1 1000=1, CONSTANT",
    "1=0 10=0 100=0, CONSTANT",
    "0=1 1=2 10=2 100=2, CONSTANT",
    "1=2 10=11 100=101 1000=1001, LINEAR",
    "1=3 10=21 100=201, LINEAR",
    "10=11 20=21 50=51, LINEAR",
    "1=2 10=2 100=11 1000=101, BATCHED",
    "1=2 10=2 100=2 1000=11, BATCHED",
    "1=2 10=5 100=35, BATCHED",
    "1=2 10=111 100=10101, SUPERLINEAR",
    "1=1 10=34 100=665, SUPERLINEAR",
    "1=2 10=11 100=11 1000=11, INCONCLUSIVE",
    "1=1 10=4 100=11 1000=33, INCONCLUSIVE",
    "1=5 10=4 100=3, INCONCLUSIVE",
    "1=2 10=2 100=101, INCONCLUSIVE",
    "1=1 10=1, INCONCLUSIVE",
    "0=0 1=1 10=1, INCONCLUSIVE",
    "10=1 20=1 30=1, INCONCLUSIVE",
  })
  void shouldClassifyCounts(String counts, Growth expected) {
    GrowthEstimate estimate = GrowthEstimate.of(counts(counts));

    assertThat(estimate.growth()).as(estimate.explanation()).isEqualTo(expected);
    assertThat(estimate.explanation()).isNotBlank();
  }

  @Test
  void shouldExplainTheRate() {
    GrowthEstimate estimate = GrowthEstimate.of(counts("1=2 10=2 100=11 1000=101"));

    assertThat(estimate.queriesPerRecord()).isEqualTo(0.1);
    assertThat(estimate.explanation()).isEqualTo("One additional query covers about 10 records.");
  }
}
