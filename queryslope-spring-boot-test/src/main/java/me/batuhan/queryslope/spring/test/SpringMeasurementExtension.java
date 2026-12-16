package me.batuhan.queryslope.spring.test;

import me.batuhan.queryslope.junit5.MeasurementLifecycle;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.util.ClassUtils;

/** Prepares JPA for the measurements of a test method. */
final class SpringMeasurementExtension implements BeforeEachCallback {

  private static final boolean JPA_PRESENT =
      isPresent("jakarta.persistence.EntityManagerFactory")
          && isPresent("org.springframework.orm.jpa.EntityManagerHolder");

  private static boolean isPresent(String className) {
    return ClassUtils.isPresent(className, SpringMeasurementExtension.class.getClassLoader());
  }

  @Override
  public void beforeEach(ExtensionContext context) {
    ApplicationContext applicationContext = SpringExtension.getApplicationContext(context);
    if (JPA_PRESENT) {
      MeasurementLifecycle.register(context, new JpaMeasurementLifecycle(applicationContext));
    }
  }
}
