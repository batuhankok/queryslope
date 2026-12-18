package me.batuhan.queryslope.server;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * A local HTTP server for the browser interface.
 *
 * <p>The server listens on the loopback address only and cannot be configured otherwise. It also
 * rejects requests that web pages of other origins send to it.
 *
 * <p>An open server keeps the JVM running until it is closed.
 *
 * @since 1.0.0
 */
public final class DashboardServer implements AutoCloseable {

  /** The default port. */
  public static final int DEFAULT_PORT = 8000;

  /** The default path. */
  public static final String DEFAULT_PATH = "/queryslope";

  private static final Pattern PATH = Pattern.compile("(/(?!\\.{1,2}(/|$))[A-Za-z0-9._~-]+)+");

  /** Must exceed the number of event streams, because each of them occupies a thread. */
  private static final int THREADS = DashboardHandler.MAX_EVENT_STREAMS + 8;

  private static final int PROBE_TIMEOUT_MILLIS = 250;

  private final HttpServer server;
  private final ExecutorService executor;
  private final URI url;

  private DashboardServer(HttpServer server, ExecutorService executor, URI url) {
    this.server = server;
    this.executor = executor;
    this.url = url;
  }

  /**
   * Starts a server.
   *
   * @param port the port, or 0 for any free port
   * @param path the path of the interface, for example {@value #DEFAULT_PATH}
   * @param content what to show
   * @throws BindException if the port is in use
   * @throws IOException if the server cannot be started for another reason
   * @throws IllegalArgumentException if the port or the path is invalid
   */
  public static DashboardServer start(int port, String path, DashboardContent content)
      throws IOException {
    Objects.requireNonNull(content, "content");
    if (port < 0 || port > 65_535) {
      throw new IllegalArgumentException("The port must be between 0 and 65535");
    }
    if (!PATH.matcher(path).matches()) {
      throw new IllegalArgumentException(
          "The path must start with a slash, must not end with one, and may contain letters,"
              + " digits, dots, hyphens, underscores and tildes");
    }
    if (port != 0 && isInUse(port)) {
      throw portInUse(port);
    }
    HttpServer server;
    try {
      server = HttpServer.create(new InetSocketAddress(loopback(), port), 0);
    } catch (BindException e) {
      throw portInUse(port);
    }
    ExecutorService executor = createExecutor();
    server.setExecutor(executor);
    server.createContext("/", new DashboardHandler(path, content));
    server.start();
    URI url = URI.create("http://localhost:" + server.getAddress().getPort() + path);
    return new DashboardServer(server, executor, url);
  }

  private static InetAddress loopback() throws IOException {
    return InetAddress.getByAddress("localhost", new byte[] {127, 0, 0, 1});
  }

  /**
   * Looks for a listener on either loopback address. Binding alone is not sufficient: some systems
   * accept it while another process listens on all addresses, or on the IPv6 address that browsers
   * try first for localhost.
   */
  private static boolean isInUse(int port) {
    for (String address : List.of("127.0.0.1", "::1")) {
      try (Socket socket = new Socket()) {
        socket.connect(new InetSocketAddress(address, port), PROBE_TIMEOUT_MILLIS);
        return true;
      } catch (IOException e) {
        // Nothing accepts connections on this address.
      }
    }
    return false;
  }

  private static BindException portInUse(int port) {
    return new BindException("Port " + port + " is in use. Choose another port.");
  }

  private static ExecutorService createExecutor() {
    AtomicInteger number = new AtomicInteger();
    ThreadPoolExecutor executor =
        new ThreadPoolExecutor(
            THREADS,
            THREADS,
            30,
            TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            task -> {
              Thread thread = new Thread(task, "queryslope-http-" + number.incrementAndGet());
              thread.setDaemon(true);
              return thread;
            });
    executor.allowCoreThreadTimeOut(true);
    return executor;
  }

  /** {@return the address of the interface} */
  public URI url() {
    return url;
  }

  /** Stops the server immediately and ends open event streams. */
  @Override
  public void close() {
    executor.shutdownNow();
    server.stop(0);
  }
}
