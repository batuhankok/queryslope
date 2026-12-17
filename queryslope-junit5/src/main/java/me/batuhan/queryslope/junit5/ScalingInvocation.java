package me.batuhan.queryslope.junit5;

import java.lang.reflect.Method;
import java.util.Optional;
import me.batuhan.queryslope.analysis.QueryExpectations;
import me.batuhan.queryslope.analysis.QueryLimitError;
import me.batuhan.queryslope.analysis.ScalingSample;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.ThrowingSupplier;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.opentest4j.TestAbortedException;

/** Supplies the parameters of one invocation of a scaling test and reports its outcome. */
final class ScalingInvocation
    implements InvocationInterceptor, AfterEachCallback, ParameterResolver {

  private final int size;
  private final ScalingRun run;
  private boolean used;
  private Measurement measurement;

  ScalingInvocation(int size, ScalingRun run) {
    this.size = size;
    this.run = run;
  }

  @Override
  public boolean supportsParameter(ParameterContext parameter, ExtensionContext context) {
    Class<?> type = parameter.getParameter().getType();
    return type == int.class || type == QuerySlopeScope.class;
  }

  @Override
  public Object resolveParameter(ParameterContext parameter, ExtensionContext context) {
    return parameter.getParameter().getType() == int.class ? size : new SingleUseScope(context);
  }

  @Override
  public void interceptTestTemplateMethod(
      Invocation<Void> invocation,
      ReflectiveInvocationContext<Method> invocationContext,
      ExtensionContext context)
      throws Throwable {
    invocation.proceed();
    QueryExpectations expectations = TestMeasurements.expectations(context);
    if (measurement != null && !expectations.isEmpty()) {
      expectations.verify(measurement);
    }
  }

  @Override
  public void afterEach(ExtensionContext context) {
    run.add(sample(context.getExecutionException()));
  }

  private ScalingSample sample(Optional<Throwable> failure) {
    if (failure.isPresent() && failure.get() instanceof TestAbortedException) {
      return ScalingSample.missing(size, Status.ABORTED);
    }
    if (failure.isPresent() && failure.get() instanceof QueryLimitError error) {
      // The work succeeded, so its measurement is still valid for the analysis.
      run.addViolations(size, error.violations());
    } else if (failure.isPresent()) {
      run.addFailure(size, failure.get());
      return ScalingSample.missing(size, Status.FAILED);
    }
    return measurement == null
        ? ScalingSample.missing(size, Status.NOT_MEASURED)
        : ScalingSample.measured(size, measurement);
  }

  private final class SingleUseScope implements QuerySlopeScope {

    private final ExtensionContext context;

    private SingleUseScope(ExtensionContext context) {
      this.context = context;
    }

    @Override
    public <T, X extends Throwable> Captured<T> capture(ThrowingSupplier<T, X> work) throws X {
      if (used) {
        throw new IllegalStateException(
            "A @QueryScalingTest must measure exactly once for each size."
                + " Put the work into one call.");
      }
      used = true;
      Captured<T> captured = TestMeasurements.capture(context, work);
      measurement = captured.measurement();
      return captured;
    }
  }
}
