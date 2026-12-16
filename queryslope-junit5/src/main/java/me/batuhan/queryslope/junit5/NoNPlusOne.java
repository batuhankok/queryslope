package me.batuhan.queryslope.junit5;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import me.batuhan.queryslope.analysis.QueryFindings;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Fails a test method that repeats a {@code SELECT} with different parameters.
 *
 * <p>The fixture must contain at least {@link #minRepetitions()} distinct related records.
 * Otherwise the repetition stays below the threshold and the test passes.
 *
 * <p>See {@link QuerySlopeExtension} for what is measured. An annotation on the method replaces the
 * same annotation on the class.
 *
 * @since 1.0.0
 */
@Documented
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.ANNOTATION_TYPE})
@ExtendWith(QuerySlopeExtension.class)
public @interface NoNPlusOne {

  /** The number of executions from which a query is suspicious, at least 2. */
  int minRepetitions() default QueryFindings.DEFAULT_MIN_REPETITIONS;
}
