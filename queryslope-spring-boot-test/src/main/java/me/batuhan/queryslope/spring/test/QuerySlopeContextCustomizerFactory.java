package me.batuhan.queryslope.spring.test;

import java.util.List;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;
import org.springframework.test.context.TestContextAnnotationUtils;

/** Adds the data source instrumentation to the contexts of {@link EnableQuerySlope} tests. */
final class QuerySlopeContextCustomizerFactory implements ContextCustomizerFactory {

  @Override
  public ContextCustomizer createContextCustomizer(
      Class<?> testClass, List<ContextConfigurationAttributes> configAttributes) {
    return TestContextAnnotationUtils.hasAnnotation(testClass, EnableQuerySlope.class)
        ? new Customizer()
        : null;
  }

  /** A record without state, so that tests with the annotation share their cached context. */
  private record Customizer() implements ContextCustomizer {

    @Override
    public void customizeContext(
        ConfigurableApplicationContext context, MergedContextConfiguration configuration) {
      BeanDefinitionRegistry registry = (BeanDefinitionRegistry) context.getBeanFactory();
      registry.registerBeanDefinition(
          DataSourceInstrumentation.class.getName(),
          BeanDefinitionBuilder.genericBeanDefinition(
                  DataSourceInstrumentation.class, DataSourceInstrumentation::new)
              .setRole(BeanDefinition.ROLE_INFRASTRUCTURE)
              .getBeanDefinition());
    }
  }
}
