package me.batuhan.queryslope.examples.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import me.batuhan.queryslope.server.RequestHistory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

/** The ports are the only values that differ from the local profile. */
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "queryslope.server.port=0")
@ActiveProfiles("local")
class LocalProfileTest {

  @Autowired private Environment environment;
  @Autowired private RequestHistory history;

  @Test
  void shouldRecordRequests() throws Exception {
    String lazy = get("/orders");
    String joined = get("/orders/joined");

    assertThat(lazy).isEqualTo(joined).contains("\"customer\":\"Customer 25\"");
    // The client can receive a response before the server has recorded the request.
    await().until(() -> history.size() == 2);
    assertThat(environment.getProperty("queryslope.slow-query-threshold")).isEqualTo("50ms");
  }

  private String get(String path) throws Exception {
    String port = environment.getRequiredProperty("local.server.port");
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
    return HttpClient.newHttpClient().send(request, BodyHandlers.ofString()).body();
  }
}
