package me.batuhan.queryslope.reporter;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import me.batuhan.queryslope.analysis.Growth;
import me.batuhan.queryslope.analysis.ScalingSample.Status;
import me.batuhan.queryslope.core.StatementCategory;
import me.batuhan.queryslope.reporter.TestReport.Counts;
import me.batuhan.queryslope.reporter.TestReport.Kind;
import me.batuhan.queryslope.reporter.TestReport.Outcome;
import me.batuhan.queryslope.reporter.TestReport.Policy;
import me.batuhan.queryslope.reporter.TestReport.Sample;
import me.batuhan.queryslope.reporter.TestReport.Statement;
import me.batuhan.queryslope.reporter.TestReport.TotalGrowth;

/**
 * Converts reports to and from JSON.
 *
 * <p>The format has a version. Members may be added within a version and are ignored by older
 * readers. A reader rejects files with a higher version.
 *
 * @since 1.0.0
 */
public final class ReportJson {

  /** The version of the format that this class writes. */
  public static final int FORMAT_VERSION = 1;

  static final String REPORT_FORMAT = "queryslope-report";
  static final String BASELINE_FORMAT = "queryslope-baseline";

  private static final long MAX_FILE_SIZE = 64L * 1024 * 1024;

  private ReportJson() {}

  /**
   * Reads a report or a baseline from a file.
   *
   * @throws InvalidReportException if the content is not a supported report
   * @throws IOException if the file cannot be read
   */
  public static QueryReport read(Path file) throws IOException {
    if (Files.size(file) > MAX_FILE_SIZE) {
      throw new InvalidReportException("The file exceeds " + MAX_FILE_SIZE + " bytes");
    }
    try {
      return parse(
          StandardCharsets.UTF_8
              .newDecoder()
              .decode(ByteBuffer.wrap(Files.readAllBytes(file)))
              .toString());
    } catch (CharacterCodingException e) {
      throw new InvalidReportException("The file is not encoded in UTF-8");
    }
  }

  /**
   * Parses a report or a baseline.
   *
   * @throws InvalidReportException if the text is not a supported report
   */
  public static QueryReport parse(String json) throws InvalidReportException {
    JsonObject root = JsonObject.of(Json.parse(json), "$");
    String format = root.string("format");
    if (!format.equals(REPORT_FORMAT) && !format.equals(BASELINE_FORMAT)) {
      throw new InvalidReportException("The file is not a QuerySlope report");
    }
    long version = root.number("version");
    if (version != FORMAT_VERSION) {
      throw new InvalidReportException(
          "Format version "
              + version
              + " is not supported. This release reads version "
              + FORMAT_VERSION);
    }
    Optional<Instant> generatedAt = Optional.empty();
    if (format.equals(REPORT_FORMAT)) {
      try {
        generatedAt = Optional.of(Instant.parse(root.string("generatedAt")));
      } catch (DateTimeException e) {
        throw root.invalid("Invalid timestamp");
      }
    }
    try {
      return new QueryReport(
          generatedAt,
          root.stringsByName("environment"),
          root.objects("tests", ReportJson::readTest));
    } catch (IllegalArgumentException e) {
      throw root.invalid("Duplicate test");
    }
  }

  /** Renders a report as indented JSON with a stable order. */
  public static String write(QueryReport report) {
    return Json.write(toMap(report));
  }

  static Map<String, Object> toMap(QueryReport report) {
    Map<String, Object> root = new LinkedHashMap<>();
    root.put("format", report.isBaseline() ? BASELINE_FORMAT : REPORT_FORMAT);
    root.put("version", FORMAT_VERSION);
    report.generatedAt().ifPresent(value -> root.put("generatedAt", value.toString()));
    root.put("environment", report.environment());
    root.put("tests", report.tests().stream().map(ReportJson::toMap).toList());
    return root;
  }

  private static Map<String, Object> toMap(TestReport test) {
    Map<String, Object> map = new LinkedHashMap<>();
    if (!test.module().isEmpty()) {
      map.put("module", test.module());
    }
    map.put("id", test.id());
    map.put("kind", test.kind().name());
    map.put("outcome", test.outcome().name());
    test.failureType().ifPresent(value -> map.put("failureType", value));
    map.put("databases", test.databases());
    if (!test.limits().isEmpty()) {
      map.put("limits", test.limits());
    }
    test.policy().ifPresent(value -> map.put("policy", toMap(value)));
    map.put("violations", test.violations());
    test.growth().ifPresent(value -> map.put("growth", toMap(value)));
    map.put("samples", test.samples().stream().map(ReportJson::toMap).toList());
    map.put("statements", test.statements().stream().map(ReportJson::toMap).toList());
    return map;
  }

  private static Map<String, Object> toMap(Policy policy) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("failOnNPlusOne", policy.failOnNPlusOne());
    map.put("failOnInconclusive", policy.failOnInconclusive());
    policy.maxQueryGrowthRatio().ifPresent(value -> map.put("maxQueryGrowthRatio", value));
    policy.maxRowsPerRecord().ifPresent(value -> map.put("maxRowsPerRecord", value));
    policy.maxValuesPerRecord().ifPresent(value -> map.put("maxValuesPerRecord", value));
    return map;
  }

  private static Map<String, Object> toMap(TotalGrowth growth) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("type", growth.type().name());
    map.put("queriesPerRecord", growth.queriesPerRecord());
    map.put("explanation", growth.explanation());
    return map;
  }

  private static Map<String, Object> toMap(Sample sample) {
    Map<String, Object> map = new LinkedHashMap<>();
    sample.size().ifPresent(value -> map.put("size", value));
    map.put("status", sample.status().name());
    sample
        .counts()
        .ifPresent(counts -> {
          map.put("executions", counts.executions());
          map.put("statements", counts.statements());
          map.put("failedExecutions", counts.failedExecutions());
          Map<String, Object> categories = new LinkedHashMap<>();
          counts.executionsByCategory().forEach((key, value) -> categories.put(key.name(), value));
          map.put("executionsByCategory", categories);
          counts.rows().ifPresent(value -> map.put("rows", value));
          counts.values().ifPresent(value -> map.put("values", value));
          map.put("complete", counts.complete());
          map.put("truncated", counts.truncated());
          counts.elapsedMicros().ifPresent(value -> map.put("elapsedMicros", value));
        });
    return map;
  }

  private static Map<String, Object> toMap(Statement statement) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("category", statement.category().name());
    statement.fingerprint().ifPresent(value -> map.put("fingerprint", value));
    statement.text().ifPresent(value -> map.put("text", value));
    map.put("executions", statement.executions());
    if (!statement.rows().isEmpty()) {
      map.put("rows", statement.rows());
    }
    if (!statement.values().isEmpty()) {
      map.put("values", statement.values());
    }
    statement.growth().ifPresent(value -> map.put("growth", value.name()));
    map.put("nPlusOne", statement.nPlusOne());
    statement.longestMicros().ifPresent(value -> map.put("longestMicros", value));
    if (!statement.callSites().isEmpty()) {
      map.put("callSites", statement.callSites());
    }
    return map;
  }

  private static TestReport readTest(JsonObject test) throws InvalidReportException {
    Kind kind = test.constant("kind", Kind.class);
    List<Sample> samples = test.objects("samples", ReportJson::readSample);
    for (int i = 0; i < samples.size(); i++) {
      boolean sized = samples.get(i).size().isPresent();
      boolean ordered =
          i == 0
              || !sized
              || samples.get(i - 1).size().orElse(0) < samples.get(i).size().getAsInt();
      if (sized != (kind == Kind.SCALING) || !ordered) {
        throw test.invalid("Invalid sample sizes");
      }
    }
    List<Statement> statements = new ArrayList<>();
    for (Statement statement : test.objects("statements", ReportJson::readStatement)) {
      if (statement.executions().size() != samples.size()
          || !matches(statement.rows(), samples)
          || !matches(statement.values(), samples)) {
        throw test.invalid("The statements do not match the samples");
      }
      statements.add(statement);
    }
    Optional<TotalGrowth> growth = test.optionalObject("growth", ReportJson::readGrowth);
    Optional<Policy> policy = test.optionalObject("policy", ReportJson::readPolicy);
    if (growth.isPresent() != (kind == Kind.SCALING) || policy.isPresent() != growth.isPresent()) {
      throw test.invalid("The growth does not match the kind of test");
    }
    return new TestReport(
        test.optionalString("module").orElse(""),
        test.string("id"),
        kind,
        test.constant("outcome", Outcome.class),
        test.optionalString("failureType"),
        test.strings("databases"),
        test.integersByName("limits"),
        policy,
        test.strings("violations"),
        growth,
        samples,
        statements);
  }

  /** Reports of version 1.0 do not contain rows and values. */
  private static boolean matches(List<Long> counts, List<Sample> samples) {
    return counts.isEmpty() || counts.size() == samples.size();
  }

  private static Policy readPolicy(JsonObject policy) throws InvalidReportException {
    return new Policy(
        policy.bool("failOnNPlusOne"),
        policy.bool("failOnInconclusive"),
        readLimit(policy, "maxQueryGrowthRatio"),
        readLimit(policy, "maxRowsPerRecord"),
        readLimit(policy, "maxValuesPerRecord"));
  }

  private static OptionalDouble readLimit(JsonObject policy, String name)
      throws InvalidReportException {
    return policy.has(name) ? OptionalDouble.of(policy.decimal(name)) : OptionalDouble.empty();
  }

  private static TotalGrowth readGrowth(JsonObject growth) throws InvalidReportException {
    return new TotalGrowth(
        growth.constant("type", Growth.class),
        growth.decimal("queriesPerRecord"),
        growth.string("explanation"));
  }

  private static Sample readSample(JsonObject sample) throws InvalidReportException {
    OptionalInt size =
        sample.has("size") ? OptionalInt.of(sample.integer("size")) : OptionalInt.empty();
    Status status = sample.constant("status", Status.class);
    Optional<Counts> counts = Optional.empty();
    if (status == Status.MEASURED) {
      OptionalLong elapsed = sample.optionalNumber("elapsedMicros");
      counts =
          Optional.of(
              new Counts(
                  sample.number("executions"),
                  sample.number("statements"),
                  sample.number("failedExecutions"),
                  sample.numbersByConstant("executionsByCategory", StatementCategory.class),
                  sample.bool("complete"),
                  sample.bool("truncated"),
                  elapsed,
                  sample.optionalNumber("rows"),
                  sample.optionalNumber("values")));
    }
    return new Sample(size, status, counts);
  }

  private static Statement readStatement(JsonObject statement) throws InvalidReportException {
    return new Statement(
        statement.constant("category", StatementCategory.class),
        statement.optionalString("fingerprint"),
        statement.optionalString("text"),
        statement.numbers("executions"),
        statement.has("growth")
            ? Optional.of(statement.constant("growth", Growth.class))
            : Optional.empty(),
        statement.bool("nPlusOne"),
        statement.optionalNumber("longestMicros"),
        statement.strings("callSites"),
        statement.has("rows") ? statement.numbers("rows") : List.of(),
        statement.has("values") ? statement.numbers("values") : List.of());
  }
}
