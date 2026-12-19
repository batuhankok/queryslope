package me.batuhan.queryslope.examples.jpa;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

final class PostgresInitializer
    implements ApplicationContextInitializer<ConfigurableApplicationContext> {

  /** Shared by all test classes and removed by Testcontainers when the JVM exits. */
  @SuppressWarnings("resource")
  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @Override
  public void initialize(ConfigurableApplicationContext context) {
    POSTGRES.start();
    TestPropertyValues.of(
            "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
            "spring.datasource.username=" + POSTGRES.getUsername(),
            "spring.datasource.password=" + POSTGRES.getPassword())
        .applyTo(context);
  }
}
