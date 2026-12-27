package me.batuhan.queryslope.junit5;

import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import java.util.stream.Stream;
import me.batuhan.queryslope.analysis.ScalingPolicy;
import org.junit.jupiter.api.extension.Extension;
import org.junit.jupiter.api.extension.ExtensionConfigurationException;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestTemplateInvocationContext;
import org.junit.jupiter.api.extension.TestTemplateInvocationContextProvider;
import org.junit.platform.commons.support.AnnotationSupport;

/** Creates one invocation per dataset size for {@link QueryScalingTest}. */
final class QueryScalingExtension implements TestTemplateInvocationContextProvider {

  @Override
  public boolean supportsTestTemplate(ExtensionContext context) {
    return TestMeasurements.isScalingTest(context);
  }

  @Override
  public Stream<TestTemplateInvocationContext> provideTestTemplateInvocationContexts(
      ExtensionContext context) {
    QueryScalingTest annotation =
        AnnotationSupport.findAnnotation(context.getRequiredTestMethod(), QueryScalingTest.class)
            .orElseThrow();
    int[] sizes = annotation.sizes();
    if (sizes.length == 0
        || Arrays.stream(sizes).anyMatch(size -> size < 0)
        || Arrays.stream(sizes).distinct().count() < sizes.length) {
      throw new ExtensionConfigurationException(
          "@QueryScalingTest requires at least one size, no negative sizes and no duplicates");
    }
    ScalingRun run = new ScalingRun(context, describe(context), sizes, policy(annotation));
    // JUnit closes the store after the last invocation, even if some of them failed or never ran.
    TestMeasurements.store(context).put(ScalingRun.class, run);
    return Arrays.stream(sizes).mapToObj(size -> new Invocation(size, run));
  }

  private static ScalingPolicy policy(QueryScalingTest annotation) {
    try {
      return new ScalingPolicy(
          annotation.failOnNPlusOne(),
          annotation.failOnInconclusive(),
          limit(annotation.maxQueryGrowthRatio()),
          limit(annotation.maxRowsPerRecord()),
          limit(annotation.maxValuesPerRecord()));
    } catch (IllegalArgumentException e) {
      throw new ExtensionConfigurationException("Invalid @QueryScalingTest: " + e.getMessage(), e);
    }
  }

  private static OptionalDouble limit(double value) {
    return value == 0 ? OptionalDouble.empty() : OptionalDouble.of(value);
  }

  private static String describe(ExtensionContext context) {
    return context.getRequiredTestClass().getSimpleName()
        + "."
        + context.getRequiredTestMethod().getName();
  }

  private record Invocation(int size, ScalingRun run) implements TestTemplateInvocationContext {

    @Override
    public String getDisplayName(int invocationIndex) {
      return "size " + size;
    }

    @Override
    public List<Extension> getAdditionalExtensions() {
      return List.of(new ScalingInvocation(size, run));
    }
  }
}
