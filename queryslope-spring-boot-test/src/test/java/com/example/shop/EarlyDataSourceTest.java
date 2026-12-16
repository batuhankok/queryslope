package com.example.shop;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.sql.DataSource;
import me.batuhan.queryslope.spring.test.EnableQuerySlope;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestContextManager;

class EarlyDataSourceTest {

  @EnableQuerySlope
  @ContextConfiguration(classes = EarlyConfiguration.class)
  static class EarlyCase {}

  @Configuration(proxyBeanMethods = false)
  static class EarlyConfiguration {

    @Bean
    static DataSource ordersDataSource() {
      return new JdbcDataSource();
    }

    @Bean
    static AuditingPostProcessor auditingPostProcessor(DataSource dataSource) {
      return new AuditingPostProcessor();
    }
  }

  /** Ordered post-processors are created before the one that instruments data sources. */
  private static final class AuditingPostProcessor implements BeanPostProcessor, Ordered {

    @Override
    public int getOrder() {
      return Ordered.HIGHEST_PRECEDENCE;
    }
  }

  @Test
  void shouldRejectDataSourcesThatCannotBeInstrumented() {
    TestContextManager manager = new TestContextManager(EarlyCase.class);

    assertThatThrownBy(() -> manager.getTestContext().getApplicationContext())
        .rootCause()
        .hasMessageContaining("'ordersDataSource' was created before QuerySlope");
  }
}
