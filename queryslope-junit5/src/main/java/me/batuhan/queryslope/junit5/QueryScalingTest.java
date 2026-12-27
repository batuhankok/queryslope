package me.batuhan.queryslope.junit5;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import me.batuhan.queryslope.analysis.ScalingAnalysis;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Runs a test method once per dataset size and checks how the number of queries grows.
 *
 * <pre>{@code
 * @QueryScalingTest(sizes = {1, 10, 100, 1000})
 * void shouldLoadOrders(int size, QuerySlopeScope scope) {
 *   createOrdersWithDistinctCustomers(size);
 *
 *   List<OrderSummary> orders = scope.capture(() -> orderService.findAll()).value();
 *
 *   assertThat(orders).hasSize(size);
 * }
 * }</pre>
 *
 * <p>Every invocation must call the {@link QuerySlopeScope} exactly once. Only that call is
 * measured, so the fixture can be created in the test method. An {@code int} parameter receives the
 * size, which also works for {@code @BeforeEach} methods.
 *
 * <p>The results are compared after the last invocation, independent of the order in which they
 * ran. If the comparison fails, the test method itself is reported as failed in addition to its
 * invocations. A size that failed, did not run or did not measure anything fails the comparison as
 * well. If every invocation is aborted, nothing is compared.
 *
 * <p>Limits such as {@link MaxQueries} can be added. They apply to the measured call of each size.
 *
 * @see ScalingAnalysis
 * @since 1.0.0
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE})
@TestTemplate
@ExtendWith({QuerySlopeExtension.class, QueryScalingExtension.class})
public @interface QueryScalingTest {

  /**
   * The dataset sizes, without duplicates. Classifying the growth requires at least three sizes
   * above 0, and the largest must be at least four times the smallest.
   */
  int[] sizes();

  /** Whether a {@code SELECT} that repeats for each record fails the test. */
  boolean failOnNPlusOne() default true;

  /** Whether growth that cannot be classified fails the test. */
  boolean failOnInconclusive() default true;

  /**
   * The largest accepted ratio between the query counts of the largest and the smallest size above
   * 0. The default 0 accepts any ratio.
   */
  double maxQueryGrowthRatio() default 0;

  /**
   * The largest accepted number of rows that are read for each additional record. The rows of all
   * statements are added up, so include the related records of the fixture. The default 0 accepts
   * any number.
   *
   * @see ScalingAnalysis#rowsPerRecord()
   * @since 1.1.0
   */
  double maxRowsPerRecord() default 0;

  /**
   * The largest accepted number of column values that are read for each additional record. This
   * detects joins that repeat the columns of the parent for each element of a collection. The
   * default 0 accepts any number.
   *
   * @see ScalingAnalysis#valuesPerRecord()
   * @since 1.1.0
   */
  double maxValuesPerRecord() default 0;
}
