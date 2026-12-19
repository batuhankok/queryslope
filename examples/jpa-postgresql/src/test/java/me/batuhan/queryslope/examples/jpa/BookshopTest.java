package me.batuhan.queryslope.examples.jpa;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import me.batuhan.queryslope.junit5.RecordCallSites;
import me.batuhan.queryslope.spring.test.EnableQuerySlope;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Transactional;

/** Runs a test against PostgreSQL, records its queries and rolls its changes back. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@SpringBootTest
@ContextConfiguration(initializers = PostgresInitializer.class)
@Import(OrderFixture.class)
@EnableQuerySlope
@RecordCallSites
@Transactional
@interface BookshopTest {}
