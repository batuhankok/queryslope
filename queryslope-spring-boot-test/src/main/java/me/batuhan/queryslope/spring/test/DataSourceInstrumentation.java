package me.batuhan.queryslope.spring.test;

import javax.sql.DataSource;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.Ordered;

/** Wraps data source beans and verifies that none was missed. */
final class DataSourceInstrumentation
    implements BeanPostProcessor, BeanFactoryAware, SmartInitializingSingleton, Ordered {

  private ConfigurableListableBeanFactory beanFactory;

  @Override
  public void setBeanFactory(BeanFactory beanFactory) {
    this.beanFactory = (ConfigurableListableBeanFactory) beanFactory;
  }

  /** Created before all unordered post-processors, so that their dependencies are instrumented. */
  @Override
  public int getOrder() {
    return Ordered.LOWEST_PRECEDENCE;
  }

  @Override
  public Object postProcessAfterInitialization(Object bean, String beanName) {
    return bean instanceof DataSource dataSource ? QuerySlopeDataSource.wrap(dataSource) : bean;
  }

  @Override
  public void afterSingletonsInstantiated() {
    for (String name : beanFactory.getBeanNamesForType(DataSource.class, true, false)) {
      if (beanFactory.containsSingleton(name)
          && !QuerySlopeDataSource.isInstrumented(beanFactory.getBean(name, DataSource.class))) {
        throw new IllegalStateException(
            "The data source bean '"
                + name
                + "' was created before QuerySlope could instrument it. This happens if a bean"
                + " post-processor depends on it. Wrap it with QuerySlopeDataSource.wrap instead.");
      }
    }
  }
}
