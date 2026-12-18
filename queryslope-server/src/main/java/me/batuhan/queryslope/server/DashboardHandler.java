package me.batuhan.queryslope.server;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import me.batuhan.queryslope.reporter.DashboardData;
import me.batuhan.queryslope.reporter.Json;
import me.batuhan.queryslope.server.RequestHistory.Entry;
import me.batuhan.queryslope.ui.ServedPage;

/**
 * Answers requests for a fixed set of paths. File names never come from a request, so there is no
 * path to traverse.
 */
final class DashboardHandler implements HttpHandler {

  static final int MAX_EVENT_STREAMS = 8;

  private static final Duration HEARTBEAT = Duration.ofSeconds(15);
  private static final String JSON = "application/json; charset=utf-8";
  private static final String TEXT = "text/plain; charset=utf-8";
  private static final String HTML = "text/html; charset=utf-8";

  /** A browser sends this header across origins only after a preflight, which is never granted. */
  private static final String WRITE_HEADER = "X-QuerySlope";

  private static final Pattern HOST =
      Pattern.compile("(localhost|127\\.0\\.0\\.1|\\[::1])(:\\d{1,5})?", Pattern.CASE_INSENSITIVE);
  private static final Pattern REQUEST_ID = Pattern.compile("requests/(\\d{1,18})");

  private final String path;
  private final DashboardContent content;
  private final Semaphore eventStreams = new Semaphore(MAX_EVENT_STREAMS);

  DashboardHandler(String path, DashboardContent content) {
    this.path = path;
    this.content = content;
  }

  @Override
  public void handle(HttpExchange exchange) throws IOException {
    try (exchange) {
      Headers headers = exchange.getResponseHeaders();
      headers.set("Cache-Control", "no-store");
      headers.set("X-Content-Type-Options", "nosniff");
      headers.set("Referrer-Policy", "no-referrer");
      headers.set("Cross-Origin-Resource-Policy", "same-origin");
      // The page has a stricter policy of its own. Frame restrictions only work as a header.
      headers.set("Content-Security-Policy", "frame-ancestors 'none'");
      Optional<String> host = localHost(exchange);
      if (host.isEmpty()) {
        // Another host name means that a web site pointed its domain at this machine.
        send(exchange, 403, TEXT, "Open the dashboard through localhost.");
        return;
      }
      String requestPath = exchange.getRequestURI().getRawPath();
      if (path.equals(requestPath)) {
        headers.set("Location", path + "/");
        sendIfRead(exchange, 308, TEXT, "");
      } else if ((path + "/").equals(requestPath)) {
        sendIfRead(exchange, 200, HTML, ServedPage.render());
      } else if (requestPath != null && requestPath.startsWith(path + "/api/")) {
        if (isSameOrigin(exchange, host.get())) {
          handleApi(exchange, requestPath.substring((path + "/api/").length()));
        } else {
          send(exchange, 403, TEXT, "Requests from other origins are not allowed.");
        }
      } else {
        send(exchange, 404, TEXT, "Not found.");
      }
    }
  }

  private static Optional<String> localHost(HttpExchange exchange) {
    List<String> hosts = exchange.getRequestHeaders().getOrDefault("Host", List.of());
    return hosts.size() == 1 && HOST.matcher(hosts.get(0)).matches()
        ? Optional.of(hosts.get(0))
        : Optional.empty();
  }

  private static boolean isSameOrigin(HttpExchange exchange, String host) {
    Headers headers = exchange.getRequestHeaders();
    String origin = headers.getFirst("Origin");
    String site = headers.getFirst("Sec-Fetch-Site");
    return (origin == null || origin.equalsIgnoreCase("http://" + host))
        && (site == null || Set.of("same-origin", "none").contains(site));
  }

  private void handleApi(HttpExchange exchange, String resource) throws IOException {
    if (resource.equals("dashboard")) {
      sendIfRead(exchange, 200, JSON, Json.write(dashboard()));
      return;
    }
    if (content.requests().isEmpty()) {
      send(exchange, 404, TEXT, "Not found.");
      return;
    }
    RequestHistory history = content.requests().get();
    Matcher details = REQUEST_ID.matcher(resource);
    if (resource.equals("requests") && exchange.getRequestMethod().equals("DELETE")) {
      clear(exchange, history);
    } else if (resource.equals("requests")) {
      sendIfRead(exchange, 200, JSON, Json.write(RequestJson.list(history)));
    } else if (resource.equals("events")) {
      streamEvents(exchange, history);
    } else if (details.matches()) {
      Optional<Entry> entry = history.find(Long.parseLong(details.group(1)));
      if (entry.isPresent()) {
        sendIfRead(
            exchange,
            200,
            JSON,
            Json.write(RequestJson.details(entry.get(), history.slowQueryThreshold())));
      } else {
        send(exchange, 404, TEXT, "The request is no longer in the history.");
      }
    } else {
      send(exchange, 404, TEXT, "Not found.");
    }
  }

  private Map<String, Object> dashboard() {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("live", content.requests().isPresent());
    data.put("settings", content.settings());
    content
        .report()
        .ifPresent(files -> data.putAll(DashboardData.load(files.report(), files.baseline())));
    return data;
  }

  private static void clear(HttpExchange exchange, RequestHistory history) throws IOException {
    if (!exchange.getRequestHeaders().containsKey(WRITE_HEADER)) {
      send(exchange, 403, TEXT, "The " + WRITE_HEADER + " header is missing.");
      return;
    }
    history.clear();
    exchange.sendResponseHeaders(204, -1);
  }

  /**
   * Announces changes without their content. Clients then load the list, so a client that missed
   * events while it was disconnected needs no special treatment.
   */
  private void streamEvents(HttpExchange exchange, RequestHistory history) throws IOException {
    if (!exchange.getRequestMethod().equals("GET")) {
      rejectMethod(exchange);
      return;
    }
    if (!eventStreams.tryAcquire()) {
      send(exchange, 503, TEXT, "Too many open dashboards. Close one of them.");
      return;
    }
    try {
      exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
      exchange.sendResponseHeaders(200, 0);
      OutputStream body = exchange.getResponseBody();
      long version = history.version();
      write(body, "retry: 2000\n" + event(history, version));
      while (!Thread.currentThread().isInterrupted()) {
        long current = history.awaitChange(version, HEARTBEAT);
        // Writing is the only way to notice that a client has disconnected.
        write(body, current == version ? ": heartbeat\n\n" : event(history, current));
        version = current;
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      eventStreams.release();
    }
  }

  private static String event(RequestHistory history, long version) {
    return "data: {\"instance\": \"" + history.instance() + "\", \"version\": " + version + "}\n\n";
  }

  private static void write(OutputStream body, String text) throws IOException {
    body.write(text.getBytes(StandardCharsets.UTF_8));
    body.flush();
  }

  private static void sendIfRead(HttpExchange exchange, int status, String type, String body)
      throws IOException {
    if (Set.of("GET", "HEAD").contains(exchange.getRequestMethod())) {
      send(exchange, status, type, body);
    } else {
      rejectMethod(exchange);
    }
  }

  private static void rejectMethod(HttpExchange exchange) throws IOException {
    exchange.getResponseHeaders().set("Allow", "GET");
    send(exchange, 405, TEXT, "Method not allowed.");
  }

  private static void send(HttpExchange exchange, int status, String type, String body)
      throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", type);
    boolean withoutBody = exchange.getRequestMethod().equals("HEAD") || bytes.length == 0;
    exchange.sendResponseHeaders(status, withoutBody ? -1 : bytes.length);
    if (!withoutBody) {
      exchange.getResponseBody().write(bytes);
    }
  }
}
