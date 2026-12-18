package me.batuhan.queryslope.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.BindException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Timeout(30)
class DashboardServerTest {

  private final HttpClient client = HttpClient.newHttpClient();
  private final RequestHistory history = new RequestHistory(50, 5, Duration.ofMillis(100));
  private DashboardServer server;

  @BeforeEach
  void startServer() throws Exception {
    server =
        DashboardServer.start(
            0,
            "/queryslope",
            new DashboardContent(
                Optional.of(history),
                Optional.empty(),
                new TreeMap<>(Map.of("queryslope.history-size", "50"))));
  }

  @AfterEach
  void stopServer() {
    server.close();
  }

  @Test
  void shouldServeThePageBelowItsPath() throws Exception {
    HttpResponse<String> redirect = get("");
    HttpResponse<String> page = get("/");

    assertThat(redirect.statusCode()).isEqualTo(308);
    assertThat(redirect.headers().firstValue("Location")).contains("/queryslope/");
    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.body()).contains("<title>QuerySlope</title>");
    assertThat(page.headers().firstValue("Cache-Control")).contains("no-store");
    assertThat(page.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
    assertThat(page.headers().firstValue("Content-Security-Policy"))
        .contains("frame-ancestors 'none'");
  }

  @Test
  void shouldDescribeRequestsWithoutValues() throws Exception {
    history.add(Requests.withQueries("/customers/{id}/orders", 6));

    String list = get("/api/requests").body();
    String details = get("/api/requests/1").body();

    assertThat(list)
        .contains("\"route\": \"/customers/{id}/orders\"", "\"executions\": 6", "\"nPlusOne\": 1");
    assertThat(details)
        .contains("\"startMicros\"", "\"SUSPECTED_N_PLUS_ONE\"", "email <> ?")
        .doesNotContain(Requests.CONFIDENTIAL);
  }

  @Test
  void shouldShowTheEffectiveSettings() throws Exception {
    assertThat(get("/api/dashboard").body())
        .contains("\"live\": true", "\"queryslope.history-size\": \"50\"");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/../",
        "/..%2f..%2fetc/passwd",
        "/app.js",
        "/api/",
        "/api/unknown",
        "/api/requests/99",
        "/api/requests/-1",
        "/api/requests/1/..",
        "//"
      })
  void shouldNotServeUnknownPaths(String path) throws Exception {
    assertThat(rawStatus("GET", "/queryslope" + path, "localhost")).isEqualTo(404);
  }

  @Test
  void shouldNotServeAnythingOutsideItsPath() throws Exception {
    assertThat(rawStatus("GET", "/", "localhost")).isEqualTo(404);
    assertThat(rawStatus("GET", "/queryslopes/", "localhost")).isEqualTo(404);
  }

  @ParameterizedTest
  @ValueSource(strings = {"localhost", "localhost:8000", "127.0.0.1:8000", "[::1]:8000"})
  void shouldAcceptLocalHostNames(String host) throws Exception {
    assertThat(rawStatus("GET", "/queryslope/api/requests", host)).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"example.com", "localhost.example.com", "127.0.0.1.example.com", "192.168.1.10"})
  void shouldRejectOtherHostNames(String host) throws Exception {
    assertThat(rawStatus("GET", "/queryslope/api/requests", host)).isEqualTo(403);
    assertThat(rawStatus("GET", "/queryslope/", host)).isEqualTo(403);
  }

  @ParameterizedTest
  @ValueSource(strings = {"http://example.com", "null", "http://localhost:1", "https://localhost"})
  void shouldRejectOtherOrigins(String origin) throws Exception {
    HttpResponse<String> response = send(request("/api/requests").header("Origin", origin));

    assertThat(response.statusCode()).isEqualTo(403);
    assertThat(response.headers().map()).doesNotContainKey("access-control-allow-origin");
  }

  @ParameterizedTest
  @ValueSource(strings = {"cross-site", "same-site"})
  void shouldRejectRequestsThatABrowserMarksAsForeign(String site) throws Exception {
    assertThat(send(request("/api/requests").header("Sec-Fetch-Site", site)).statusCode())
        .isEqualTo(403);
  }

  @Test
  void shouldNotGrantPreflightRequests() throws Exception {
    HttpResponse<String> response =
        send(
            request("/api/requests")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "http://example.com")
                .header("Access-Control-Request-Method", "DELETE"));

    assertThat(response.statusCode()).isEqualTo(403);
    assertThat(response.headers().map()).doesNotContainKey("access-control-allow-methods");
  }

  @Test
  void shouldClearTheHistoryOnlyWithTheExpectedHeader() throws Exception {
    history.add(Requests.withQueries("/orders", 1));

    assertThat(send(request("/api/requests").DELETE()).statusCode()).isEqualTo(403);
    assertThat(history.size()).isEqualTo(1);

    assertThat(send(request("/api/requests").DELETE().header("X-QuerySlope", "clear")).statusCode())
        .isEqualTo(204);
    assertThat(history.size()).isZero();
  }

  @Test
  void shouldRejectOtherMethods() throws Exception {
    assertThat(
            send(request("/api/requests").POST(HttpRequest.BodyPublishers.ofString("{}")))
                .statusCode())
        .isEqualTo(405);
    assertThat(send(request("/").DELETE()).statusCode()).isEqualTo(405);
  }

  @Test
  void shouldAnnounceChangesAndAcceptReconnections() throws Exception {
    String version;
    try (BufferedReader events = openEvents()) {
      assertThat(events.readLine()).isEqualTo("retry: 2000");
      assertThat(events.readLine()).contains("\"version\": 0");
      events.readLine();
      history.add(Requests.withQueries("/orders", 1));
      version = events.readLine();
      assertThat(version).contains("\"version\": 1", history.instance());
    }

    history.add(Requests.withQueries("/orders", 1));
    try (BufferedReader events = openEvents()) {
      events.readLine();
      assertThat(events.readLine()).contains("\"version\": 2", history.instance());
    }
  }

  @Test
  void shouldLimitEventStreamsAndReleaseThemAfterDisconnection() throws Exception {
    List<BufferedReader> open = new ArrayList<>();
    for (int i = 0; i < DashboardHandler.MAX_EVENT_STREAMS; i++) {
      open.add(openEvents());
    }
    assertThat(eventStatus()).isEqualTo(503);
    assertThat(get("/api/requests").statusCode()).isEqualTo(200);

    for (BufferedReader events : open) {
      events.close();
    }
    // The server notices a disconnected client when it writes to it.
    int status = 503;
    while (status == 503) {
      history.clear();
      Thread.sleep(20);
      status = eventStatus();
    }
    assertThat(status).isEqualTo(200);
  }

  @Test
  void shouldListenOnTheLoopbackAddressOnly() throws Exception {
    for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
      for (InetAddress address : Collections.list(network.getInetAddresses())) {
        if (!address.isLoopbackAddress() && !address.isLinkLocalAddress()) {
          assertThatExceptionOfType(IOException.class)
              .isThrownBy(() -> {
                try (Socket socket = new Socket()) {
                  socket.connect(new InetSocketAddress(address, server.url().getPort()), 500);
                }
              });
        }
      }
    }
  }

  @Test
  void shouldReportAPortThatIsUsedByAnotherDashboard() {
    int port = server.url().getPort();

    assertThatExceptionOfType(BindException.class)
        .isThrownBy(() -> DashboardServer.start(port, "/queryslope", emptyContent()))
        .withMessage("Port " + port + " is in use. Choose another port.");
  }

  @Test
  void shouldReportAPortThatAnotherProcessUsesOnAllAddresses() throws Exception {
    try (ServerSocket other = new ServerSocket(0)) {
      assertThatExceptionOfType(BindException.class)
          .isThrownBy(
              () -> DashboardServer.start(other.getLocalPort(), "/queryslope", emptyContent()));
    }
  }

  @Test
  void shouldReleaseThePortAndEndStreamsWhenClosed() throws Exception {
    int port = server.url().getPort();
    BufferedReader events = openEvents();

    server.close();

    assertStreamEnds(events);
    assertThatExceptionOfType(ConnectException.class).isThrownBy(() -> get("/"));
    try (DashboardServer next = DashboardServer.start(port, "/queryslope", emptyContent())) {
      assertThat(next.url()).hasPort(port);
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"", "/", "queryslope", "/queryslope/", "/a/../b", "/a b", "/a//b", "/<a>"})
  void shouldRejectInvalidPaths(String path) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> DashboardServer.start(0, path, emptyContent()))
        .withMessageStartingWith("The path must start with a slash");
  }

  @Test
  void shouldReadReportFilesAgainForEveryRequest(@TempDir Path directory) throws Exception {
    Path report = directory.resolve("report.json");
    try (DashboardServer reports =
        DashboardServer.start(
            0, "/tools/reports", DashboardContent.ofReport(report, Optional.empty()))) {
      URI dashboard = URI.create(reports.url() + "/api/dashboard");
      HttpRequest load = HttpRequest.newBuilder(dashboard).build();

      assertThat(send(load).body()).contains("\"reportError\"", "\"live\": false");

      try (InputStream sample = getClass().getResourceAsStream("report.json")) {
        Files.copy(sample, report);
      }
      assertThat(send(load).body())
          .contains("OrderQueriesTest#shouldLoadOrders()")
          .doesNotContain("reportError");

      Files.writeString(report, "{\"tests\": ");
      assertThat(send(load).body()).contains("\"reportError\"");

      URI requests = URI.create(reports.url() + "/api/requests");
      assertThat(send(HttpRequest.newBuilder(requests).build()).statusCode()).isEqualTo(404);
    }
  }

  @Test
  void shouldCompareTheReportWithItsBaseline(@TempDir Path directory) throws Exception {
    Path report = directory.resolve("report.json");
    Path baseline = directory.resolve("baseline.json");
    try (InputStream sample = getClass().getResourceAsStream("report.json")) {
      Files.copy(sample, report);
    }
    try (DashboardServer reports =
        DashboardServer.start(
            0, "/queryslope", DashboardContent.ofReport(report, Optional.of(baseline)))) {
      HttpRequest load =
          HttpRequest.newBuilder(URI.create(reports.url() + "/api/dashboard")).build();

      assertThat(send(load).body())
          .contains("\"comparisonError\"", "OrderQueriesTest#shouldLoadOrders()");

      Files.copy(report, baseline);
      assertThat(send(load).body())
          .contains("\"comparison\"", "\"verdict\"")
          .doesNotContain("comparisonError");
    }
  }

  private static DashboardContent emptyContent() {
    return new DashboardContent(Optional.empty(), Optional.empty(), new TreeMap<>());
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create(server.url() + path));
  }

  private HttpResponse<String> get(String path) throws Exception {
    return send(request(path));
  }

  private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
    return send(request.build());
  }

  private HttpResponse<String> send(HttpRequest request) throws Exception {
    return client.send(request, BodyHandlers.ofString());
  }

  private BufferedReader openEvents() throws Exception {
    HttpResponse<InputStream> response =
        client.send(request("/api/events").build(), BodyHandlers.ofInputStream());
    assertThat(response.statusCode()).isEqualTo(200);
    return new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8));
  }

  /** Depending on the timing, the client sees a regular end or a closed connection. */
  private static void assertStreamEnds(BufferedReader events) {
    try {
      assertThat(events.lines().count()).isLessThan(10);
    } catch (UncheckedIOException e) {
      assertThat(e).isNotNull();
    }
  }

  private int eventStatus() throws Exception {
    HttpResponse<InputStream> response =
        client.send(request("/api/events").build(), BodyHandlers.ofInputStream());
    response.body().close();
    return response.statusCode();
  }

  /** Sends a request as it is, because HTTP clients normalize paths and protect the host header. */
  private int rawStatus(String method, String path, String host) throws IOException {
    try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.url().getPort())) {
      String head = method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close";
      socket.getOutputStream().write((head + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
      BufferedReader reader =
          new BufferedReader(
              new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
      return Integer.parseInt(reader.readLine().split(" ")[1]);
    }
  }
}
