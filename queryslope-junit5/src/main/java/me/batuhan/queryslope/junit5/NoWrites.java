package me.batuhan.queryslope.junit5;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Fails a test method that executes a statement which modifies rows or the schema, or that calls a
 * procedure.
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
public @interface NoWrites {}
