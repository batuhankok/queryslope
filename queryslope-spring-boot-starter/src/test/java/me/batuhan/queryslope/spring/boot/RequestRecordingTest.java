package me.batuhan.queryslope.spring.boot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.example.shop.TestApplication;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import me.batuhan.queryslope.server.RequestHistory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.context.ConfigurableApplicationContext;

@Timeout(60)
class RequestRecordingTest {

  private static ConfigurableApplicationContext application;

  private final HttpClient client = HttpClient.newHttpClient();

  @BeforeAll
  static void startApplication() {
    application = TestApplication.run("--queryslope.enabled=true", "--queryslope.history-size=10");
  }

  @AfterAll
  static void stopApplication() {
    application.close();
  }

  @BeforeEach
  void clearHistory() {
    application.getBean(RequestHistory.class).clear();
  }

  @Test
  void shouldRecordTheRouteAndQueriesOfARequest() throws Exception {
    assertThat(get("/customers/42?token=hunter2").body()).isEqualTo("Customer 42");

    assertThat(latestRequest())
        .contains(
            "\"method\": \"GET\"",
            "\"route\": \"/customers/{id}\"",
            "\"status\": 200",
            "\"executions\": 1",
            "\"complete\": true",
            "select name from customers where id = ?",
            "com.example.shop.OrderController.customer(OrderController.java:")
        .doesNotContain("customers/42", "Customer 42", "= 42", "hunter2");
  }

  @Test
  void shouldReportASuspectedNPlusOneQuery() throws Exception {
    get("/orders");

    assertThat(latestRequest())
        .contains("\"executions\": 7", "\"nPlusOne\": 1", "\"SUSPECTED_N_PLUS_ONE\"");
  }

  @Test
  void shouldRecordWritesAndOtherStatusCodes() throws Exception {
    send(request("/orders?customer=7").POST(BodyPublishers.noBody()));

    assertThat(latestRequest())
        .contains("\"method\": \"POST\"", "\"status\": 201", "\"category\": \"INSERT\"");
  }

  @Test
  void shouldDistinguishRequestsWithoutQueries() throws Exception {
    get("/status");

    assertThat(latestRequest())
        .contains("\"executions\": 0", "\"instrumented\": true", "\"timeline\": []");
  }

  @Test
  void shouldNotRecordThePathOfUnknownRoutes() throws Exception {
    assertThat(get("/reset/secret-token").statusCode()).isEqualTo(404);

    assertThat(latestRequest()).contains("\"status\": 404").doesNotContain("secret-token");
  }

  @Test
  void shouldRecordFailuresWithoutTheirMessage() throws Exception {
    assertThat(get("/archive").statusCode()).isEqualTo(500);

    assertThat(latestRequest())
        .contains("\"status\": 500", "\"failureType\": \"org.springframework.jdbc.")
        .doesNotContain("\"asynchronous\": true", "not found");
  }

  @Test
  void shouldLabelAsynchronousRequests() throws Exception {
    assertThat(get("/export").body()).isEqualTo("done");

    assertThat(latestRequest())
        .contains("\"asynchronous\": true", "select count(*) from orders")
        .doesNotContain("\"status\"", "select count(*) from customers");
    assertThat(get(dashboard("/api/requests")).body()).containsOnlyOnce("\"route\"");
  }

  @Test
  void shouldSeparateConcurrentRequests() throws Exception {
    List<CompletableFuture<HttpResponse<String>>> responses = new ArrayList<>();
    for (int limit = 1; limit <= 8; limit++) {
      HttpRequest request = HttpRequest.newBuilder(application("/orders?limit=" + limit)).build();
      responses.add(client.sendAsync(request, BodyHandlers.ofString()));
    }
    responses.forEach(CompletableFuture::join);
    awaitRequests(8);

    String requests = get(dashboard("/api/requests")).body();
    for (int limit = 1; limit <= 8; limit++) {
      assertThat(requests).containsOnlyOnce("\"executions\": " + (limit + 1) + ",");
    }
    assertThat(requests).doesNotContain("\"complete\": false");
  }

  @Test
  void shouldKeepTheLatestRequestsOnly() throws Exception {
    get("/status");
    awaitRequests(1);
    long first = latestId();
    for (int i = 1; i < 25; i++) {
      get("/status");
    }
    await().until(() -> latestId() == first + 24);

    String requests = get(dashboard("/api/requests")).body();
    assertThat(requests.split("\"startedAt\"", -1)).hasSize(11);
  }

  @Test
  void shouldNotRecordRequestsToTheDashboard() throws Exception {
    get(dashboard("/"));
    get(dashboard("/api/dashboard"));

    assertThat(get(dashboard("/api/requests")).body()).contains("\"requests\": []");
  }

  /** The client can receive a response before the server has recorded the request. */
  private static void awaitRequests(int count) {
    await().until(() -> application.getBean(RequestHistory.class).size() == count);
  }

  private String latestRequest() throws Exception {
    awaitRequests(1);
    return get(dashboard("/api/requests/" + latestId())).body();
  }

  private long latestId() throws Exception {
    String requests = get(dashboard("/api/requests")).body();
    return Long.parseLong(requests.replaceAll("(?s).*?\"id\": (\\d+).*", "$1"));
  }

  private URI dashboard(String path) {
    return URI.create(application.getBean(DashboardLifecycle.class).url().orElseThrow() + path);
  }

  private URI application(String path) {
    return TestApplication.url(application, path);
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(application(path));
  }

  private HttpResponse<String> get(String path) throws Exception {
    return send(request(path));
  }

  private HttpResponse<String> get(URI uri) throws Exception {
    return send(HttpRequest.newBuilder(uri));
  }

  private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
    return client.send(request.build(), BodyHandlers.ofString());
  }
}
