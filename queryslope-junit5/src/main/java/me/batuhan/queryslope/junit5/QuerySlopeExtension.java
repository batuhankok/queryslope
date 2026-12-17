package me.batuhan.queryslope.junit5;

import java.lang.reflect.Method;
import me.batuhan.queryslope.analysis.QueryExpectations;
import me.batuhan.queryslope.core.Captured;
import me.batuhan.queryslope.core.ExecutionRecorder;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.ThreadExclusion;
import me.batuhan.queryslope.core.ThrowingSupplier;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Store;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.junit.jupiter.api.extension.TestInstanceFactoryContext;
import org.junit.jupiter.api.extension.TestInstancePreConstructCallback;

/**
 * Enforces query limits such as {@link MaxQueries} and provides {@link QuerySlopeScope} parameters.
 *
 * <p>Limits apply to the body of the test method, from its first to its last statement.
 * {@code @BeforeEach} and {@code @AfterEach} methods, class level fixtures and transaction
 * management around the method are not measured. Fixtures created in the body count, unless the
 * test is a {@link QueryScalingTest}. Limits also apply to each invocation of parameterized and
 * repeated tests, but not to dynamic tests.
 *
 * <p>If the test method fails, its exception is reported and the limits are not evaluated.
 *
 * <p>Results are written to {@code target/queryslope} or {@code build/queryslope}. The
 * configuration parameters {@code queryslope.report.enabled} and {@code
 * queryslope.report.directory} change this.
 *
 * <p>The annotations register this extension. Statements executed by fixtures of registered test
 * classes do not affect measurements of tests that run in parallel. To get the same for the
 * remaining test classes, enable the automatic extension detection of JUnit.
 *
 * @since 1.0.0
 */
public final class QuerySlopeExtension
    implements BeforeAllCallback,
        TestInstancePreConstructCallback,
        BeforeEachCallback,
        AfterEachCallback,
        InvocationInterceptor,
        ParameterResolver {

  @Override
  public void beforeAll(ExtensionContext context) {
    excludeThread(context);
  }

  /** Also covers work between construction and setup, such as starting a Spring context. */
  @Override
  public void preConstructTestInstance(
      TestInstanceFactoryContext factoryContext, ExtensionContext context) {
    excludeThread(context);
  }

  @Override
  public ExtensionContextScope getTestInstantiationExtensionContextScope(
      ExtensionContext rootContext) {
    return ExtensionContextScope.TEST_METHOD;
  }

  @Override
  public void beforeEach(ExtensionContext context) {
    excludeThread(context);
  }

  @Override
  public void afterEach(ExtensionContext context) {
    if (!TestMeasurements.isScalingTest(context)) {
      TestResult.save(context);
    }
  }

  private static void excludeThread(ExtensionContext context) {
    ThreadExclusion exclusion = ExecutionRecorder.excludeCurrentThread();
    // JUnit closes the store on the same thread, after all teardown callbacks of the context.
    TestMeasurements.store(context).put(exclusion, closing(exclusion));
  }

  @SuppressWarnings("deprecation") // JUnit 5.12 does not close AutoCloseable values
  private static Store.CloseableResource closing(ThreadExclusion exclusion) {
    return exclusion::close;
  }

  @Override
  public void interceptTestMethod(
      Invocation<Void> invocation,
      ReflectiveInvocationContext<Method> invocationContext,
      ExtensionContext context)
      throws Throwable {
    enforceLimits(invocation, context);
  }

  @Override
  public void interceptTestTemplateMethod(
      Invocation<Void> invocation,
      ReflectiveInvocationContext<Method> invocationContext,
      ExtensionContext context)
      throws Throwable {
    if (TestMeasurements.isScalingTest(context)) {
      invocation.proceed();
    } else {
      enforceLimits(invocation, context);
    }
  }

  private static void enforceLimits(Invocation<Void> invocation, ExtensionContext context)
      throws Throwable {
    QueryExpectations expectations = TestMeasurements.expectations(context);
    if (expectations.isEmpty()) {
      invocation.proceed();
      return;
    }
    Measurement measurement = TestMeasurements.capture(context, invocation::proceed).measurement();
    TestResult.of(context).setBodyMeasurement(measurement);
    expectations.verify(measurement);
  }

  @Override
  public boolean supportsParameter(ParameterContext parameter, ExtensionContext context) {
    return parameter.getParameter().getType() == QuerySlopeScope.class
        && context.getTestMethod().isPresent()
        && !TestMeasurements.isScalingTest(context);
  }

  @Override
  public Object resolveParameter(ParameterContext parameter, ExtensionContext context) {
    TestResult result = TestResult.of(context);
    return new QuerySlopeScope() {
      @Override
      public <T, X extends Throwable> Captured<T> capture(ThrowingSupplier<T, X> work) throws X {
        Captured<T> captured = TestMeasurements.capture(context, work);
        result.addScopeMeasurement(captured.measurement());
        return captured;
      }
    };
  }
}
