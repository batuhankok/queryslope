package me.batuhan.queryslope.junit5;

import java.lang.annotation.Annotation;
import java.util.Optional;
import java.util.function.Supplier;
import me.batuhan.queryslope.analysis.QueryExpectations;
import me.batuhan.queryslope.core.CaptureOptions;
import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.core.QuerySlope;
import me.batuhan.queryslope.core.ThrowingSupplier;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.ExtensionContext.Store;
import org.junit.platform.commons.support.AnnotationSupport;

/** Takes measurements with the configuration that applies to a test. */
final class TestMeasurements {

  private static final Namespace NAMESPACE = Namespace.create(TestMeasurements.class);

  private TestMeasurements() {}

  static Store store(ExtensionContext context) {
    return context.getStore(NAMESPACE);
  }

  /** Returns the value of a context and creates it on first use. */
  @SuppressWarnings("deprecation") // Its replacement, computeIfAbsent, requires JUnit 6.0.
  static <T> T shared(ExtensionContext context, Class<T> type, Supplier<T> factory) {
    return store(context).getOrComputeIfAbsent(type, key -> factory.get(), type);
  }

  static <T, X extends Throwable> Captured<T> capture(
      ExtensionContext context, ThrowingSupplier<T, X> work) throws X {
    MeasurementLifecycle lifecycle =
        store(context).get(MeasurementLifecycle.class, MeasurementLifecycle.class);
    if (lifecycle == null) {
      return QuerySlope.capture(options(context), work);
    }
    lifecycle.beforeMeasurement();
    return QuerySlope.<T, X>capture(
        options(context),
        () -> {
          T value = work.get();
          lifecycle.beforeMeasurementEnds();
          return value;
        });
  }

  static QueryExpectations expectations(ExtensionContext context) {
    QueryExpectations expectations = QueryExpectations.none();
    Optional<MaxQueries> maxQueries = find(context, MaxQueries.class);
    if (maxQueries.isPresent()) {
      expectations = expectations.maxQueries(maxQueries.get().value());
    }
    Optional<MaxSelects> maxSelects = find(context, MaxSelects.class);
    if (maxSelects.isPresent()) {
      expectations = expectations.maxSelects(maxSelects.get().value());
    }
    Optional<MaxInserts> maxInserts = find(context, MaxInserts.class);
    if (maxInserts.isPresent()) {
      expectations = expectations.maxInserts(maxInserts.get().value());
    }
    Optional<MaxUpdates> maxUpdates = find(context, MaxUpdates.class);
    if (maxUpdates.isPresent()) {
      expectations = expectations.maxUpdates(maxUpdates.get().value());
    }
    if (find(context, NoDeletes.class).isPresent()) {
      expectations = expectations.noDeletes();
    }
    if (find(context, NoWrites.class).isPresent()) {
      expectations = expectations.noWrites();
    }
    Optional<NoNPlusOne> noNPlusOne = find(context, NoNPlusOne.class);
    if (noNPlusOne.isPresent()) {
      expectations = expectations.noNPlusOne(noNPlusOne.get().minRepetitions());
    }
    return expectations;
  }

  static boolean isScalingTest(ExtensionContext context) {
    return context
        .getTestMethod()
        .flatMap(method -> AnnotationSupport.findAnnotation(method, QueryScalingTest.class))
        .isPresent();
  }

  private static CaptureOptions options(ExtensionContext context) {
    return find(context, RecordCallSites.class)
        .map(annotation ->
            annotation.value().length > 0
                ? annotation.value()
                : new String[] {context.getRequiredTestClass().getPackageName()})
        .map(CaptureOptions.DEFAULT::withCallSitesIn)
        .orElse(CaptureOptions.DEFAULT);
  }

  /** Looks at the method first and then at its class and the enclosing classes of nested tests. */
  private static <A extends Annotation> Optional<A> find(ExtensionContext context, Class<A> type) {
    Optional<A> annotation =
        context.getTestMethod().flatMap(method -> AnnotationSupport.findAnnotation(method, type));
    Class<?> testClass = context.getRequiredTestClass();
    while (annotation.isEmpty() && testClass != null) {
      annotation = AnnotationSupport.findAnnotation(testClass, type);
      testClass = testClass.getEnclosingClass();
    }
    return annotation;
  }
}
