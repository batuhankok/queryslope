package me.batuhan.queryslope.spring.boot;

import jakarta.servlet.Filter;
import java.util.List;
import me.batuhan.queryslope.core.CaptureLimits;
import me.batuhan.queryslope.core.CaptureOptions;
import me.batuhan.queryslope.server.RequestHistory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.DispatcherServlet;

/**
 * Records requests and starts the dashboard if {@code queryslope.enabled} is {@code true}.
 *
 * @since 1.0.0
 */
@AutoConfiguration
@ConditionalOnProperty(name = "queryslope.enabled", havingValue = "true")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({Filter.class, DispatcherServlet.class})
@EnableConfigurationProperties(QuerySlopeProperties.class)
public class QuerySlopeAutoConfiguration {

  /** Lower than the defaults for tests, because many requests are kept at the same time. */
  private static final CaptureLimits LIMITS = new CaptureLimits(500, 100, 10_000);

  // Static, so that the configuration class is not created before other post-processors.
  @Bean
  static DataSourceInstrumentation querySlopeDataSourceInstrumentation() {
    return new DataSourceInstrumentation();
  }

  @Bean
  RequestHistory querySlopeRequestHistory(QuerySlopeProperties properties) {
    return new RequestHistory(
        properties.historySize(), properties.minRepetitions(), properties.slowQueryThreshold());
  }

  @Bean
  DashboardLifecycle querySlopeDashboardLifecycle(
      QuerySlopeProperties properties, RequestHistory history, BeanFactory beanFactory) {
    return new DashboardLifecycle(
        properties, history, applicationPackages(properties, beanFactory));
  }

  @Bean
  RequestRecordingFilter querySlopeRequestRecordingFilter(
      QuerySlopeProperties properties,
      RequestHistory history,
      DashboardLifecycle dashboard,
      BeanFactory beanFactory) {
    String[] packages = applicationPackages(properties, beanFactory).toArray(String[]::new);
    CaptureOptions options = CaptureOptions.DEFAULT.withLimits(LIMITS);
    return new RequestRecordingFilter(
        packages.length == 0 ? options : options.withCallSitesIn(packages),
        history,
        dashboard::isServing);
  }

  private static List<String> applicationPackages(
      QuerySlopeProperties properties, BeanFactory beanFactory) {
    if (!properties.applicationPackages().isEmpty()) {
      return properties.applicationPackages();
    }
    return AutoConfigurationPackages.has(beanFactory)
        ? AutoConfigurationPackages.get(beanFactory)
        : List.of();
  }
}
