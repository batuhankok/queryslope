package me.batuhan.queryslope.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import me.batuhan.queryslope.reporter.ReportOperations;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class QuerySlopeCliTest {

  @TempDir private Path directory;
  private String joined;
  private String lazy;
  private final ByteArrayOutputStream out = new ByteArrayOutputStream();
  private final ByteArrayOutputStream err = new ByteArrayOutputStream();

  @BeforeEach
  void copyReports() throws IOException {
    joined = copy("joined.json").toString();
    lazy = copy("lazy.json").toString();
  }

  private Path copy(String name) throws IOException {
    Path target = directory.resolve(name);
    try (InputStream stream = getClass().getResourceAsStream(name)) {
      Files.copy(stream, target);
    }
    return target;
  }

  @Test
  void shouldRecordABaselineAndDetectARegression() {
    String baseline = directory.resolve(".queryslope/baseline.json").toString();

    assertThat(run("baseline", joined, "--baseline", baseline)).isZero();
    assertThat(run("baseline", lazy, "--baseline", baseline)).isEqualTo(2);
    assertThat(run("check", joined, "--baseline", baseline)).isZero();
    assertThat(run("check", lazy, "--baseline=" + baseline)).isEqualTo(1);
    assertThat(run("baseline", lazy, "--baseline", baseline, "--replace")).isZero();

    assertThat(output(out)).contains("Size 10: the number of queries increased from 1 to 11.");
    assertThat(output(err)).contains("already exists");
  }

  @Test
  void shouldCompareTwoReports() {
    Path target = directory.resolve("comparison");

    assertThat(
            run("compare", "--baseline", joined, "--current", lazy, "--output", target.toString()))
        .isEqualTo(1);
    assertThat(run("compare", "--baseline", lazy, "--current", joined)).isZero();

    assertThat(target.resolve("report.html")).exists();
    assertThat(target.resolve("comparison.json")).exists();
  }

  @Test
  void shouldWriteAReportInAllFormats() {
    Path target = directory.resolve("report");

    assertThat(run("report", lazy, "--output", target.toString())).isZero();

    assertThat(target).isDirectoryContaining("glob:**report.html");
    assertThat(target).isDirectoryContaining("glob:**junit.xml");
    assertThat(output(out)).contains("Report: ");
  }

  @Test
  void shouldReturnAnErrorForInvalidFiles() throws IOException {
    Path damaged = Files.writeString(directory.resolve("damaged.json"), "{\"version\": 1");

    assertThat(run("check", damaged.toString())).isEqualTo(2);
    assertThat(run("serve", directory.resolve("missing.json").toString())).isEqualTo(2);

    assertThat(output(err)).contains("Failed to load", "does not exist");
    assertThat(output(out)).isEmpty();
  }

  @Test
  void shouldNotServeOrRecordOnCiServers() {
    ReportOperations ci = new ReportOperations(Map.of("CI", "true"));

    assertThat(run(ci, "serve", lazy)).isEqualTo(2);
    assertThat(run(ci, "compare", "--baseline", joined, "--current", lazy, "--serve")).isEqualTo(2);
    assertThat(run(ci, "baseline", lazy, "--baseline", directory + "/new.json")).isEqualTo(2);

    assertThat(directory.resolve("new.json")).doesNotExist();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          serve                             | The path of a report is missing.
          serve a.json b.json               | Only one report is expected.
          serve a.json --port               | The option --port requires a value.
          serve a.json --port high          | The port must be a number.
          serve a.json --prot 9000          | Unknown option --prot.
          serve a.json -p 9000              | Unknown option -p.
          report a.json                     | The option --output is missing.
          compare --current a.json          | The option --baseline is missing.
          compare a.json b.json             | Unexpected argument a.json.
          baseline a.json --replace=yes     | The option --replace has no value.
          check a.json --output x --output y | The option --output occurs more than once.
          """)
  void shouldExplainInvalidArguments(String arguments, String message) {
    assertThat(run(arguments.split(" "))).isEqualTo(2);

    assertThat(output(err))
        .startsWith(message + " Run queryslope help " + arguments.split(" ")[0])
        .hasLineCount(1);
  }

  @Test
  void shouldListCommands() {
    assertThat(run("help")).isZero();
    assertThat(run("--help")).isZero();
    assertThat(output(out)).contains("serve", "Exit codes:");

    assertThat(run()).isEqualTo(2);
    assertThat(run("publish")).isEqualTo(2);
    assertThat(output(err)).contains("Unknown command publish.");
  }

  @ParameterizedTest
  @EnumSource(Command.class)
  void shouldDescribeEveryOption(Command command) {
    assertThat(run("help", command.toString())).isZero();

    assertThat(command.options()).allSatisfy(option -> assertThat(output(out)).contains(option));
    assertThat(command.flags()).allSatisfy(flag -> assertThat(output(out)).contains(flag));
  }

  private int run(String... arguments) {
    return run(new ReportOperations(Map.of()), arguments);
  }

  private int run(ReportOperations operations, String... arguments) {
    return new QuerySlopeCli(operations, stream(out), stream(err)).run(List.of(arguments));
  }

  private static PrintStream stream(ByteArrayOutputStream target) {
    return new PrintStream(target, true, StandardCharsets.UTF_8);
  }

  private static String output(ByteArrayOutputStream stream) {
    return stream.toString(StandardCharsets.UTF_8);
  }
}
