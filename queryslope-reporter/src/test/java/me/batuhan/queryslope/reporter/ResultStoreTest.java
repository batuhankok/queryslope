package me.batuhan.queryslope.reporter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResultStoreTest {

  @TempDir private Path directory;

  private static TestReport invoiceTest(int number) {
    return Reports.limited("InvoiceTest#case" + number + "()", Outcome.PASSED, number, true);
  }

  @Test
  void shouldCollectResultsOfParallelTests() throws Exception {
    ExecutorService executor = Executors.newFixedThreadPool(8);
    List<Future<?>> runs = new ArrayList<>();
    for (int i = 0; i < 40; i++) {
      int number = i;
      runs.add(
          executor.submit(() -> {
            ResultStore store = new ResultStore(directory);
            store.save(invoiceTest(number), new TreeMap<>());
            return store.writeReport();
          }));
    }
    for (Future<?> run : runs) {
      run.get();
    }
    executor.shutdown();

    assertThat(ReportJson.read(directory.resolve("report.json")).tests()).hasSize(40);
    try (Stream<Path> files = Files.list(directory)) {
      assertThat(files.map(file -> file.getFileName().toString()))
          .containsExactlyInAnyOrder(
              "report.json", "report.html", "summary.md", "junit.xml", "queries.csv", "results");
    }
  }

  @Test
  void shouldReplaceTheResultOfARepeatedTest() throws IOException {
    ResultStore store = new ResultStore(directory);
    store.save(Reports.lazy(), new TreeMap<>());
    store.save(Reports.joined(), new TreeMap<>());

    assertThat(store.writeReport().tests()).containsExactly(Reports.joined());
  }

  @Test
  void shouldKeepOtherResultsIfOneIsDamaged() throws IOException {
    ResultStore store = new ResultStore(directory);
    store.save(Reports.lazy(), new TreeMap<>());
    Files.writeString(directory.resolve("results/damaged.json"), "{");

    assertThat(store.writeReport().tests()).containsExactly(Reports.lazy());
  }
}
