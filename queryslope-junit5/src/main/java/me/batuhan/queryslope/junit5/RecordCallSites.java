package me.batuhan.queryslope.junit5;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Records which application code executed each statement and shows it in failure messages.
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
public @interface RecordCallSites {

  /**
   * The packages that contain application code, including their subpackages. Defaults to the
   * package of the test class.
   */
  String[] value() default {};
}
