package me.batuhan.queryslope.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicReference;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import me.batuhan.queryslope.server.DashboardContent.ReportFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(30)
class ReportServerTest {

  @TempDir private Path directory;
  private Path report;
  private final ReportServer server = new ReportServer(new ReportOperations(Map.of()));

  @BeforeEach
  void copyReport() throws IOException {
    report = directory.resolve("report.json");
    try (InputStream sample = getClass().getResourceAsStream("report.json")) {
      Files.copy(sample, report);
    }
  }

  @Test
  void shouldServeUntilInterrupted() throws Exception {
    BlockingQueue<String> console = new ArrayBlockingQueue<>(1);
    AtomicReference<OperationResult> result = new AtomicReference<>();
    Thread thread =
        new Thread(() ->
            result.set(server.serve(files(Optional.empty()), 0, "/queryslope", console::add)));
    thread.start();

    URI url = URI.create(console.take().replaceAll("(?s)Dashboard available at (\\S+).*", "$1/"));
    HttpRequest request = HttpRequest.newBuilder(url).build();
    assertThat(HttpClient.newHttpClient().send(request, BodyHandlers.discarding()).statusCode())
        .isEqualTo(200);

    thread.interrupt();
    thread.join();
    assertThat(result.get().verdict()).isEqualTo(Verdict.PASS);
    try (ServerSocket released = new ServerSocket(url.getPort())) {
      assertThat(released.isBound()).isTrue();
    }
  }

  @Test
  void shouldNotBlockCiServers() {
    OperationResult result =
        new ReportServer(new ReportOperations(Map.of("CI", "true")))
            .serve(files(Optional.empty()), 0, "/queryslope", message -> {});

    assertThat(result.verdict()).isEqualTo(Verdict.ERROR);
    assertThat(result.message()).contains("cannot run on a CI server");
  }

  @Test
  void shouldReportProblemsInsteadOfStarting() throws Exception {
    Path missing = directory.resolve("missing.json");
    assertThat(serve(new ReportFiles(missing, Optional.empty()), 0, "/queryslope"))
        .contains("does not exist. Run the tests first.");
    assertThat(serve(files(Optional.of(missing)), 0, "/queryslope")).contains("does not exist");
    assertThat(serve(files(Optional.empty()), 0, "queryslope")).contains("must start with a slash");
    try (ServerSocket other = new ServerSocket(0)) {
      assertThat(serve(files(Optional.empty()), other.getLocalPort(), "/queryslope"))
          .contains("is in use");
    }
    Files.writeString(report, "{");
    assertThat(serve(files(Optional.empty()), 0, "/queryslope")).contains("Failed to load");
  }

  private ReportFiles files(Optional<Path> baseline) {
    return new ReportFiles(report, baseline);
  }

  private String serve(ReportFiles files, int port, String path) {
    OperationResult result = server.serve(files, port, path, message -> {});
    assertThat(result.verdict()).isEqualTo(Verdict.ERROR);
    return result.message();
  }
}
