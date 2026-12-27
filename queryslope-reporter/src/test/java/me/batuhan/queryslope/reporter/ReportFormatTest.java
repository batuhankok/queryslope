package me.batuhan.queryslope.reporter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.networknt.schema.InputFormat;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import javax.xml.parsers.DocumentBuilderFactory;
import me.batuhan.queryslope.analysis.Growth;
import me.batuhan.queryslope.reporter.ReportComparison.Result;
import me.batuhan.queryslope.reporter.ReportComparison.TestComparison;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;

class ReportFormatTest {

  /**
   * Text that could break out of one of the formats. The bidirectional override reorders displayed
   * text.
   */
  private static final String HOSTILE =
      "</script><script>alert(1)</script> ]]> & \"quoted\" | `code` [link](javascript:alert(1))"
          + " @everyone\n# Heading\r\u0000\u001b[31m\u202e\uD800 =1+1";

  private static String golden(String name) throws IOException {
    return resource("/golden/" + name);
  }

  private static String resource(String name) throws IOException {
    try (InputStream stream = ReportFormatTest.class.getResourceAsStream(name)) {
      assertThat(stream).as(name).isNotNull();
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static QueryReport hostile() {
    TestReport test = Reports.lazy();
    return Reports.of(
        new TestReport(
            HOSTILE,
            "=cmd#" + HOSTILE,
            test.kind(),
            Outcome.PASSED,
            Optional.of(HOSTILE),
            List.of(HOSTILE),
            test.limits(),
            test.policy(),
            List.of(HOSTILE),
            test.growth(),
            test.samples(),
            List.of(Reports.statement(HOSTILE, true, 1L, 2L, 3L))));
  }

  @Test
  void shouldMatchTheGoldenFiles() throws IOException {
    QueryReport report = Reports.complete();
    Optional<ReportComparison> comparison =
        Optional.of(ReportComparison.compare(Reports.of(Reports.joined()), report));

    assertThat(ReportJson.write(report)).isEqualTo(golden("report.json"));
    assertThat(ReportJson.write(report.toBaseline())).isEqualTo(golden("baseline.json"));
    assertThat(MarkdownReport.render(report, comparison)).isEqualTo(golden("summary.md"));
    assertThat(JunitXmlReport.render(report, comparison)).isEqualTo(golden("junit.xml"));
    assertThat(CsvReport.render(report).replace("\r\n", "\n")).isEqualTo(golden("queries.csv"));
    assertThat(TextReport.render(report, comparison)).isEqualTo(golden("console.txt"));
  }

  @Test
  void shouldReadWhatItWrites() throws IOException {
    for (QueryReport report :
        List.of(Reports.complete(), Reports.complete().toBaseline(), hostile())) {
      assertThat(ReportJson.parse(ReportJson.write(report))).isEqualTo(report);
    }
  }

  @Test
  void shouldFollowThePublishedSchema() throws IOException {
    JsonSchema schema =
        JsonSchemaFactory.getInstance(VersionFlag.V202012)
            .getSchema(resource("report-v1.schema.json"));

    for (QueryReport report :
        List.of(Reports.complete(), Reports.complete().toBaseline(), hostile())) {
      assertThat(schema.validate(ReportJson.write(report), InputFormat.JSON)).isEmpty();
    }
    assertThat(schema.validate("{\"format\": \"queryslope-report\"}", InputFormat.JSON))
        .isNotEmpty();
  }

  @Test
  void shouldIgnoreMembersOfLaterReleases() throws IOException {
    String json =
        golden("report.json")
            .replaceFirst("\"version\": 1,", "\"version\": 1, \"new\": {\"a\": [1]},");

    assertThat(ReportJson.parse(json)).isEqualTo(Reports.complete());
  }

  @Test
  void shouldRejectOtherVersions() throws IOException {
    String json = golden("report.json").replaceFirst("\"version\": 1", "\"version\": 2");

    assertThatThrownBy(() -> ReportJson.parse(json))
        .isInstanceOf(InvalidReportException.class)
        .hasMessage("Format version 2 is not supported. This release reads version 1");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "[]",
        "{",
        "{\"format\": \"other\", \"version\": 1}",
        "{\"format\": \"queryslope-baseline\", \"format\": \"queryslope-baseline\"}",
        "{\"format\": \"queryslope-baseline\", \"version\": 1}",
        "{\"format\": \"queryslope-baseline\", \"version\": 1, \"tests\": [{\"id\": \"secret-value\"}]}",
        "{\"format\": \"queryslope-report\", \"version\": 1, \"generatedAt\": \"today\", \"tests\": []}",
        "{\"format\": \"queryslope-baseline\", \"version\": 1, \"tests\": []} x",
        "{\"format\": \"queryslope-baseline\", \"version\": 1e999, \"tests\": []}",
        "{\"format\": \"queryslope-baseline\", \"version\": 01, \"tests\": []}",
        "{\"format\": \"\\x\"}"
      })
  void shouldRejectInvalidReports(String json) {
    assertThatThrownBy(() -> ReportJson.parse(json))
        .isInstanceOf(InvalidReportException.class)
        .hasMessageNotContaining("secret-value");
  }

  @Test
  void shouldRejectInconsistentReports() throws IOException {
    String json = golden("report.json");

    for (String changed :
        List.of(
            json.replaceFirst("\"executions\": 2,", "\"executions\": -2,"),
            json.replaceFirst("\"executions\": \\[1, 10, 100]", "\"executions\": [1, 10]"),
            json.replaceFirst("\"rows\": \\[1, 10, 100]", "\"rows\": [1, 10]"),
            json.replaceFirst("\"size\": 10,", "\"size\": 1,"),
            json.replaceFirst("\"kind\": \"SCALING\"", "\"kind\": \"LIMITS\""))) {
      assertThat(changed).isNotEqualTo(json);
      assertThatThrownBy(() -> ReportJson.parse(changed))
          .isInstanceOf(InvalidReportException.class);
    }
  }

  @Test
  void shouldLimitTheNestingDepth() {
    assertThatThrownBy(() -> ReportJson.parse("[".repeat(100_000)))
        .isInstanceOf(InvalidReportException.class)
        .hasMessageContaining("Too many nested levels");
  }

  @Test
  void shouldKeepHostileTextInsideXmlValues() throws Exception {
    ReportComparison comparison =
        new ReportComparison(
            Verdict.REGRESSION,
            List.of(),
            List.of(
                new TestComparison(
                    HOSTILE, Result.REGRESSED, List.of(HOSTILE), List.of(), List.of(), List.of())));
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    Document document =
        factory
            .newDocumentBuilder()
            .parse(
                new ByteArrayInputStream(
                    JunitXmlReport.render(hostile(), Optional.of(comparison))
                        .getBytes(StandardCharsets.UTF_8)));

    assertThat(document.getElementsByTagName("*").getLength()).isEqualTo(7);
    assertThat(document.getElementsByTagName("failure").item(1).getTextContent())
        .startsWith("</script><script>alert(1)</script> ]]> & \"quoted\"")
        .contains("\n# Heading");
  }

  @Test
  void shouldNotCreateFormulasInCsv() {
    assertThat(CsvReport.escape("=1+1")).isEqualTo("'=1+1");
    assertThat(CsvReport.escape("@SUM(A1)")).isEqualTo("'@SUM(A1)");
    assertThat(CsvReport.escape("\t=1")).isEqualTo("'\t=1");
    assertThat(CsvReport.escape("a \"b\", c")).isEqualTo("\"a \"\"b\"\", c\"");
    assertThat(CsvReport.render(hostile())).contains(",\"'=cmd#</script>");
  }

  @Test
  void shouldNotCreateMarkupInMarkdown() {
    QueryReport report = hostile();
    String markdown =
        MarkdownReport.render(report, Optional.of(ReportComparison.compare(Reports.of(), report)));

    assertThat(markdown)
        .doesNotContain("<script", "`", "](", "@everyone", "\n# Heading", "\u202e", "\u001b")
        .contains("&#60;/script&#62;");
    assertThat(markdown.lines().filter(line -> line.startsWith("| <code>")))
        .allSatisfy(line -> assertThat(line.split(" \\| ")).hasSizeBetween(3, 4));
  }

  @Test
  void shouldNotControlTheTerminal() {
    assertThat(TextReport.render(hostile(), Optional.empty()))
        .doesNotContain("\u001b", "\u202e", "\r", "\u0000");
  }

  @Test
  void shouldEmbedHostileTextSafelyInHtml() {
    String page = HtmlReport.render(hostile(), Optional.empty());

    assertThat(page)
        .containsOnlyOnce("<script>")
        .doesNotContain("<script>alert")
        .doesNotContain("\u0000");
  }

  @Test
  void shouldNameTestsWithoutPackageAndParameters() {
    assertThat(Reports.lazy().shortName()).isEqualTo("OrderServiceTest#shouldLoadOrders");
    assertThat(
            Reports.scaling(
                    "com.example.ATest$Nested#run(int[])[3]", Growth.CONSTANT, List.of(), List.of())
                .shortName())
        .isEqualTo("ATest$Nested#run[3]");
  }
}
