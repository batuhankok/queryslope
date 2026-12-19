package me.batuhan.queryslope.spring.boot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.example.shop.TestApplication;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import javax.sql.DataSource;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import me.batuhan.queryslope.server.RequestHistory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

@Timeout(60)
@ExtendWith(OutputCaptureExtension.class)
class QuerySlopeAutoConfigurationTest {

  private static final AutoConfigurations CONFIGURATION =
      AutoConfigurations.of(QuerySlopeAutoConfiguration.class);

  private final WebApplicationContextRunner runner =
      new WebApplicationContextRunner()
          .withConfiguration(CONFIGURATION)
          .withPropertyValues("queryslope.server.port=0");

  @ParameterizedTest
  @ValueSource(strings = {"queryslope.history-size=50", "queryslope.enabled=false"})
  void shouldDoNothingUnlessEnabled(String property) {
    runner
        .withPropertyValues(property)
        .run(context ->
            assertThat(context)
                .doesNotHaveBean(RequestHistory.class)
                .doesNotHaveBean(DataSourceInstrumentation.class)
                .doesNotHaveBean(DashboardLifecycle.class)
                .doesNotHaveBean(RequestRecordingFilter.class));
  }

  @Test
  void shouldLeaveDataSourcesUnchangedByDefault() {
    try (ConfigurableApplicationContext application = TestApplication.run()) {
      assertThat(application.getBean(DataSource.class)).isNotInstanceOf(QuerySlopeDataSource.class);
    }
  }

  @Test
  void shouldDoNothingOutsideServletApplications() {
    new ApplicationContextRunner()
        .withConfiguration(CONFIGURATION)
        .withPropertyValues("queryslope.enabled=true")
        .run(context -> assertThat(context).doesNotHaveBean(DashboardLifecycle.class));
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIGURATION)
        .withPropertyValues("queryslope.enabled=true")
        .run(context -> assertThat(context).doesNotHaveBean(DashboardLifecycle.class));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "queryslope.history-size=0",
        "queryslope.min-repetitions=1",
        "queryslope.server.port=70000",
        "queryslope.server.path=dashboard"
      })
  void shouldRejectInvalidSettings(String property) {
    runner
        .withPropertyValues("queryslope.enabled=true", property)
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void shouldShowTheEffectiveSettings() throws Exception {
    try (ConfigurableApplicationContext application =
        TestApplication.run(
            "--queryslope.enabled=true",
            "--queryslope.server.path=/dev/queries",
            "--queryslope.slow-query-threshold=2s")) {
      URI url = application.getBean(DashboardLifecycle.class).url().orElseThrow();

      assertThat(url).hasPath("/dev/queries").hasHost("localhost");
      assertThat(get(URI.create(url + "/api/dashboard")))
          .contains(
              "\"queryslope.slow-query-threshold\": \"2000 ms\"",
              "\"queryslope.application-packages\": \"com.example.shop\"",
              "\"queryslope.report-file\": \"not set\"");
    }
  }

  @Test
  void shouldKeepTheApplicationRunningIfThePortIsInUse(CapturedOutput output) throws Exception {
    try (ServerSocket other = new ServerSocket(0);
        ConfigurableApplicationContext application =
            TestApplication.run(
                "--queryslope.enabled=true", "--queryslope.server.port=" + other.getLocalPort())) {
      assertThat(get(TestApplication.url(application, "/status"))).isEqualTo("UP");
      assertThat(output)
          .contains("Set queryslope.server.port to another port.")
          .doesNotContain("dashboard available");
      assertThat(application.getBean(RequestHistory.class).size()).isZero();
    }
  }

  @Test
  void shouldSeparateApplicationContexts() throws Exception {
    try (ConfigurableApplicationContext first = TestApplication.run("--queryslope.enabled=true");
        ConfigurableApplicationContext second = TestApplication.run("--queryslope.enabled=true")) {
      get(TestApplication.url(first, "/status"));

      // The client can receive the response before the server has recorded the request.
      RequestHistory history = first.getBean(RequestHistory.class);
      await().until(() -> history.size() == 1);
      assertThat(second.getBean(RequestHistory.class).size()).isZero();
    }
  }

  @Test
  void shouldReleaseThePortWhenTheApplicationStops() {
    int port;
    try (ConfigurableApplicationContext first = TestApplication.run("--queryslope.enabled=true")) {
      port = first.getBean(DashboardLifecycle.class).url().orElseThrow().getPort();
    }

    try (ConfigurableApplicationContext next =
        TestApplication.run("--queryslope.enabled=true", "--queryslope.server.port=" + port)) {
      assertThat(next.getBean(DashboardLifecycle.class).isServing()).isTrue();
    }
  }

  private static String get(URI uri) throws Exception {
    return HttpClient.newHttpClient()
        .send(HttpRequest.newBuilder(uri).build(), BodyHandlers.ofString())
        .body();
  }
}
