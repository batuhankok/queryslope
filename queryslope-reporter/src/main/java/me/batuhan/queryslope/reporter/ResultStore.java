package me.batuhan.queryslope.reporter;

import java.io.IOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.stream.Stream;

/**
 * Collects the results of all test processes of a module.
 *
 * <p>Every test has its own file, named after its key. Parallel processes therefore never write the
 * same file, results survive a crash of the test process, and repeating a test replaces its result.
 * Results of deleted tests remain until the build directory is cleaned, as with the reports of the
 * build tool.
 *
 * @since 1.0.0
 */
public final class ResultStore {

  private static final Logger LOGGER = System.getLogger(ResultStore.class.getName());

  /** File locks apply to the whole JVM, so threads need a lock of their own. */
  private static final Object AGGREGATION = new Object();

  private final Path directory;
  private final Path results;

  /**
   * Uses a report directory.
   *
   * @param directory the directory for the report, for example {@code target/queryslope}
   */
  public ResultStore(Path directory) {
    this.directory = directory;
    this.results = directory.resolve("results");
  }

  /** Saves the result of one test. May be called concurrently. */
  public void save(TestReport test, SortedMap<String, List<String>> environment)
      throws IOException {
    Files.createDirectories(results);
    QueryReport report = new QueryReport(Optional.of(Instant.now()), environment, List.of(test));
    ReportWriter.replace(results.resolve(fileName(test)), ReportJson.write(report));
  }

  /**
   * Writes the report of all results saved so far. Every process calls this when it ends, and the
   * last one produces the complete report.
   *
   * @return the report
   */
  public QueryReport writeReport() throws IOException {
    Files.createDirectories(results);
    synchronized (AGGREGATION) {
      try (FileChannel channel =
              FileChannel.open(
                  results.resolve(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
          FileLock lock = channel.lock()) {
        if (!lock.isValid()) {
          throw new IOException("Failed to lock " + results);
        }
        List<QueryReport> saved = new ArrayList<>();
        for (Path file : files()) {
          try {
            saved.add(ReportJson.read(file));
          } catch (InvalidReportException e) {
            // One damaged file must not hide the other results. Comparisons list the missing test.
            LOGGER.log(Level.WARNING, "Skipped the result " + file + ". " + e.getMessage());
          }
        }
        QueryReport report = QueryReport.merge(saved, Instant.now());
        ReportWriter.write(report, Optional.empty(), directory);
        return report;
      }
    }
  }

  private List<Path> files() throws IOException {
    try (Stream<Path> files = Files.list(results)) {
      return files
          .filter(file -> file.getFileName().toString().endsWith(".json"))
          .sorted()
          .toList();
    }
  }

  private static String fileName(TestReport test) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(test.key().getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, 16) + ".json";
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform must provide SHA-256", e);
    }
  }
}
