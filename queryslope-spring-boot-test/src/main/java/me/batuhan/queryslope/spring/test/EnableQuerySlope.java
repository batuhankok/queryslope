package me.batuhan.queryslope.spring.test;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import me.batuhan.queryslope.junit5.QuerySlopeExtension;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Instruments all {@link javax.sql.DataSource} beans of a Spring test.
 *
 * <pre>{@code
 * @SpringBootTest
 * @EnableQuerySlope
 * @Transactional
 * class OrderServiceTest {
 *
 *   @Test
 *   @MaxQueries(1)
 *   void shouldLoadOrdersWithOneQuery() {
 *     orderService.findAll();
 *   }
 * }
 * }</pre>
 *
 * <p>The beans are replaced by {@linkplain me.batuhan.queryslope.jdbc.QuerySlopeDataSource
 * wrappers}. Inject them as {@code DataSource} and use {@code unwrap} to reach the original type.
 * The application context is not shared with tests that do not use this annotation.
 *
 * <p>If a JPA persistence context is bound to the test transaction, QuerySlope keeps it from
 * distorting the result:
 *
 * <ul>
 *   <li>Before a measurement it flushes and clears the persistence context and evicts the
 *       second-level cache. Pending changes of the fixture are not measured, and entities of the
 *       fixture are detached afterwards.
 *   <li>Before the measurement ends it flushes the persistence context again, so that pending
 *       changes of the measured code are counted.
 * </ul>
 *
 * <p>Without a test transaction only the second-level cache is evicted. The measured code then runs
 * in its own transactions.
 *
 * <p>Only the test thread is measured. Queries of an embedded web server run on other threads and
 * make the measurement incomplete, which fails the test.
 *
 * @since 1.0.0
 */
@Documented
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@ExtendWith({QuerySlopeExtension.class, SpringMeasurementExtension.class})
public @interface EnableQuerySlope {}
