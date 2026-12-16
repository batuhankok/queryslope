package com.example.shop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import me.batuhan.queryslope.spring.test.EnableQuerySlope;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Runs a test against PostgreSQL and rolls its changes back. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@SpringBootTest
@ContextConfiguration(initializers = PostgresTest.Initializer.class)
@EnableQuerySlope
@Transactional
@interface PostgresTest {

  final class Initializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    /** Shared by all test classes and removed by Testcontainers when the JVM exits. */
    @SuppressWarnings("resource")
    private static final PostgreSQLContainer POSTGRES =
        new PostgreSQLContainer("postgres:17-alpine");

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
}
