package me.batuhan.queryslope.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * Classifies query counts measured for different dataset sizes.
 *
 * <p>The classification looks at the number of additional queries per additional record between
 * neighboring sizes. It follows fixed rules:
 *
 * <ul>
 *   <li>At least {@value #MIN_SAMPLES} positive sizes are required, and the largest must be at
 *       least {@value #MIN_SPAN} times the smallest. Size 0 is ignored, because empty datasets
 *       often skip queries.
 *   <li>Equal counts are {@link Growth#CONSTANT}.
 *   <li>Counts that decrease, stop growing or grow ever more slowly are {@link
 *       Growth#INCONCLUSIVE}. A typical cause is a fixture that shares related records instead of
 *       creating distinct ones.
 *   <li>A rate that increases by more than {@value #RATE_TOLERANCE} times is {@link
 *       Growth#SUPERLINEAR}.
 *   <li>Otherwise the growth is proportional. {@value #LINEAR_RATE} queries per record separate
 *       {@link Growth#LINEAR} from {@link Growth#BATCHED}.
 * </ul>
 *
 * @param growth the classification
 * @param queriesPerRecord the additional queries per additional record between the two largest
 *     sizes, or 0 if there are fewer than two
 * @param explanation one sentence that names the evidence
 * @since 1.0.0
 */
public record GrowthEstimate(Growth growth, double queriesPerRecord, String explanation) {

  static final int MIN_SAMPLES = 3;
  static final int MIN_SPAN = 4;
  static final double RATE_TOLERANCE = 1.5;
  static final double LINEAR_RATE = 0.5;

  /**
   * Classifies counts.
   *
   * @param countsBySize the query count for each dataset size
   */
  public static GrowthEstimate of(Map<Integer, Long> countsBySize) {
    NavigableMap<Integer, Long> counts = new TreeMap<>(countsBySize).tailMap(0, false);
    double rate = 0;
    if (counts.size() < MIN_SAMPLES) {
      return inconclusive(
          rate,
          "At least "
              + MIN_SAMPLES
              + " sizes above 0 are required, but "
              + counts.size()
              + " were measured.");
    }
    List<Double> rates = ratesOf(counts);
    rate = rates.get(rates.size() - 1);
    double previousRate = rates.get(rates.size() - 2);
    int smallest = counts.firstKey();
    int largest = counts.lastKey();

    if (largest < (long) smallest * MIN_SPAN) {
      return inconclusive(
          rate, "The largest size must be at least " + MIN_SPAN + " times the smallest size.");
    }
    if (counts.values().stream().distinct().count() == 1) {
      return new GrowthEstimate(
          Growth.CONSTANT,
          0,
          "The count stayed at "
              + counts.get(largest)
              + " from size "
              + smallest
              + " to "
              + largest
              + ".");
    }
    if (rates.stream().anyMatch(value -> value < 0)) {
      return inconclusive(rate, "The count decreased for a larger size.");
    }
    if (rate == 0) {
      return inconclusive(
          rate,
          "The count grew at first but not between the two largest sizes."
              + " Check that the fixture creates distinct related records.");
    }
    if (previousRate == 0 && rate >= LINEAR_RATE) {
      return inconclusive(rate, "The count started to grow only at the largest size.");
    }
    if (rate >= LINEAR_RATE && rate > previousRate * RATE_TOLERANCE) {
      return new GrowthEstimate(
          Growth.SUPERLINEAR,
          rate,
          format("The rate increased from %.2f to %.2f queries per record.", previousRate, rate));
    }
    if (rate * RATE_TOLERANCE < previousRate) {
      return inconclusive(
          rate,
          format(
              "The rate dropped from %.2f to %.2f queries per record,"
                  + " so the growth is not proportional.",
              previousRate, rate));
    }
    return rate >= LINEAR_RATE
        ? new GrowthEstimate(
            Growth.LINEAR, rate, format("Each additional record costs about %.2f queries.", rate))
        : new GrowthEstimate(
            Growth.BATCHED,
            rate,
            format("One additional query covers about %.0f records.", 1 / rate));
  }

  private static List<Double> ratesOf(NavigableMap<Integer, Long> counts) {
    List<Double> rates = new ArrayList<>();
    Map.Entry<Integer, Long> previous = null;
    for (Map.Entry<Integer, Long> current : counts.entrySet()) {
      if (previous != null) {
        rates.add(
            (current.getValue() - previous.getValue())
                / (double) (current.getKey() - previous.getKey()));
      }
      previous = current;
    }
    return rates;
  }

  private static GrowthEstimate inconclusive(double rate, String explanation) {
    return new GrowthEstimate(Growth.INCONCLUSIVE, rate, explanation);
  }

  private static String format(String pattern, Object... arguments) {
    return String.format(Locale.ROOT, pattern, arguments);
  }
}
