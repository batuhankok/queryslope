package com.example.shop;

import static me.batuhan.queryslope.analysis.QuerySlopeAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariDataSource;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import me.batuhan.queryslope.core.Measurement;
import me.batuhan.queryslope.core.StatementCategory;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import me.batuhan.queryslope.junit5.MaxInserts;
import me.batuhan.queryslope.junit5.MaxQueries;
import me.batuhan.queryslope.junit5.NoNPlusOne;
import me.batuhan.queryslope.junit5.NoWrites;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import me.batuhan.queryslope.spring.test.EnableQuerySlope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:enable-queryslope")
@EnableQuerySlope
@Transactional
class EnableQuerySlopeTest {

  @Autowired private DataSource dataSource;
  @Autowired private OrderFixture fixture;
  @Autowired private OrderService orderService;
  @Autowired private CustomerRepository customers;

  @BeforeEach
  void createOrders() {
    fixture.createOrders(10);
  }

  @AfterEach
  void queryAfterTheTest() {
    customers.count();
  }

  @Test
  void shouldInstrumentTheDataSource() throws Exception {
    assertThat(QuerySlopeDataSource.isInstrumented(dataSource)).isTrue();
    assertThat(dataSource.unwrap(HikariDataSource.class)).isNotNull();
  }

  @Test
  @MaxQueries(1)
  @NoWrites
  @NoNPlusOne
  void shouldMeasureOnlyTheTestMethod() {
    assertThat(orderService.findAllWithJoin()).hasSize(10);
  }

  @Test
  void shouldNotServeQueriesFromThePersistenceContext(QuerySlopeScope scope) {
    Measurement measurement = scope.measure(() -> orderService.findAllLazily());

    assertThat(measurement.executionCount(StatementCategory.SELECT)).isEqualTo(11);
  }

  @Test
  void shouldCountPendingChangesOfTheMeasuredCode(QuerySlopeScope scope) {
    Measurement measurement =
        scope.measure(() -> customers.findAll().get(0).rename("Renamed customer"));

    assertThat(measurement).hasAtMostUpdates(1);
    assertThat(measurement.statementCount(StatementCategory.UPDATE)).isEqualTo(1);
  }

  @Test
  @MaxInserts(1)
  void shouldFlushBeforeTheTestMethodEnds() {
    customers.save(new Customer("New customer"));
  }

  @Test
  void shouldReportQueriesOfServerThreads(QuerySlopeScope scope) throws Exception {
    AtomicInteger visibleOrders = new AtomicInteger(-1);
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/orders",
        exchange -> {
          visibleOrders.set(orderService.findAllWithJoin().size());
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });
    server.setExecutor(Executors.newSingleThreadExecutor());
    server.start();
    URI uri = URI.create("http://localhost:" + server.getAddress().getPort() + "/orders");

    Measurement measurement =
        scope.measure(() ->
            HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri).build(), BodyHandlers.discarding()));
    server.stop(0);

    // The server thread has its own transaction, so it cannot see the uncommitted fixture either.
    assertThat(visibleOrders).hasValue(0);
    assertThat(measurement.executionCount()).isZero();
    assertThat(measurement.unattributedExecutionCount()).isEqualTo(1);
    assertThatThrownBy(() -> assertThat(measurement).hasAtMostQueries(5))
        .hasMessageContaining("The measurement is incomplete.");
  }

  @Nested
  class NestedTests {

    @Test
    void shouldInheritTheInstrumentation(QuerySlopeScope scope) {
      List<OrderSummary> summaries =
          scope.capture(() -> orderService.findAllWithJdbcJoin()).value();

      assertThat(summaries).hasSize(10);
    }
  }
}
