package me.batuhan.queryslope.server;

import java.io.IOException;
import java.net.BindException;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;
import me.batuhan.queryslope.reporter.DashboardData;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import me.batuhan.queryslope.server.DashboardContent.ReportFiles;

/**
 * Shows report files until the user stops the process. Build tools and the command line share this
 * operation.
 *
 * @since 1.0.0
 */
public final class ReportServer {

  private final ReportOperations operations;

  /**
   * Creates the operation.
   *
   * @param operations detects CI servers
   */
  public ReportServer(ReportOperations operations) {
    this.operations = operations;
  }

  /**
   * Starts a server and waits until the calling thread is interrupted or the JVM exits.
   *
   * <p>The operation refuses to run on a CI server, where it would block the job. It also fails if
   * the report cannot be loaded, the port is in use or the path is invalid.
   *
   * @param files the report and its baseline
   * @param port the port, or 0 for any free port
   * @param path the path of the interface
   * @param console receives the address
   */
  public OperationResult serve(ReportFiles files, int port, String path, Consumer<String> console) {
    if (operations.isCiServer()) {
      return error(
          "The server cannot run on a CI server. Keep report.html as an artifact instead.");
    }
    if (!Files.exists(files.report())) {
      return error("The file " + files.report() + " does not exist. Run the tests first.");
    }
    Map<String, Object> data = DashboardData.load(files.report(), files.baseline());
    for (String problem : new String[] {"reportError", "comparisonError"}) {
      if (data.containsKey(problem)) {
        return error(data.get(problem).toString());
      }
    }
    DashboardServer server;
    try {
      server =
          DashboardServer.start(
              port, path, DashboardContent.ofReport(files.report(), files.baseline()));
    } catch (BindException | IllegalArgumentException e) {
      return error(e.getMessage());
    } catch (IOException e) {
      return error("The server could not be started. " + e.getMessage());
    }
    waitForInterruption(server, console);
    return new OperationResult(Verdict.PASS, "The server was stopped.");
  }

  private static void waitForInterruption(DashboardServer server, Consumer<String> console) {
    Thread hook = new Thread(server::close, "queryslope-shutdown");
    Runtime.getRuntime().addShutdownHook(hook);
    try (server) {
      console.accept("Dashboard available at " + server.url() + "\nPress Ctrl+C to stop.");
      new CountDownLatch(1).await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      removeHook(hook);
    }
  }

  /** Build tools keep their JVM, where a remaining hook would prevent unloading the classes. */
  private static void removeHook(Thread hook) {
    try {
      Runtime.getRuntime().removeShutdownHook(hook);
    } catch (IllegalStateException e) {
      // The JVM is already shutting down and runs the hook.
    }
  }

  private static OperationResult error(String message) {
    return new OperationResult(Verdict.ERROR, message);
  }
}
