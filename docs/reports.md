# Reports and baselines

Every test run writes a report of the measured tests, whether they pass or fail. A baseline is a reviewed
report that later runs are compared with.

## Files

The report is written to `target/queryslope` in Maven projects and to `build/queryslope` in Gradle projects:

| File | Content |
| --- | --- |
| `report.html` | A page that opens without a server or network access |
| `report.json` | All results in a versioned format |
| `summary.md` | A short summary for pull requests and job pages |
| `junit.xml` | Violated limits and regressions in the XML format that CI servers read for JUnit results |
| `comparison.json` | The comparison with the baseline, if there was one |
| `queries.csv` | One row per measurement |
| `results/` | One file per test, from which the report is assembled |

Each test has its own file in `results`, so parallel tests and forks do not overwrite each other. Every test
process assembles the report when it ends, and the last one writes the complete report. Results of deleted or
renamed tests remain until the build directory is cleaned, so run `clean` before recording or checking a
baseline.

A test appears in the report if it has limits, is a `@QueryScalingTest` or uses a `QuerySlopeScope`
parameter. For a test with limits, the report contains the measurement of the whole method.

The report distinguishes two kinds of failed tests. A violated limit is a failure in `junit.xml`. A test that
failed for any other reason is an error, because its queries could not be analyzed. Only the exception type of
such a test is recorded.

## Configuration

Set these JUnit configuration parameters in `junit-platform.properties` or as system properties of the test
process:

| Parameter | Default | Meaning |
| --- | --- | --- |
| `queryslope.report.enabled` | `true` | Whether to write a report |
| `queryslope.report.directory` | build directory | The directory for the report |
| `queryslope.module` | empty | A prefix for test IDs, required to merge reports of modules that contain the same test |

Without a Maven or Gradle build file next to the compiled tests or in the working directory, no report is
written unless a directory is configured.

## Baselines

Keep the baseline in `.queryslope/baseline.json` and commit it. It contains query counts and redacted
statements, but no timings, timestamps or source locations. Recording the same results again does not change
the file.

The [command line](command-line.md) and the [plugins for Maven and Gradle](build-tools.md) offer these
operations. `ReportOperations` in `queryslope-reporter` provides them in Java:

```java
ReportOperations operations = new ReportOperations();
Path report = Path.of("target/queryslope/report.json");

operations.record(report, ReportOperations.DEFAULT_BASELINE, false);

OperationResult result =
    operations.check(report, Optional.of(ReportOperations.DEFAULT_BASELINE), Optional.empty());
System.out.println(result.message());
System.exit(result.verdict().exitCode());
```

- `record`, named `baseline` in the tools, is the only operation that writes a baseline. It replaces an
  existing one only if the last argument is `true`. Tests with violated limits are accepted and counted in the
  message. Failed tests and incomplete measurements are refused. The operation also refuses to run on a CI
  server, which is detected by the variables `CI`, `JENKINS_URL`, `TF_BUILD` and `TEAMCITY_VERSION`.
- `compare` compares two reports, or a report with a baseline. It can write a report that includes the
  comparison.
- `check` also fails if the current report contains violated limits. Without a baseline, it checks only the
  limits.
- `report` writes a report in all formats and can combine several reports.

| Verdict | Exit code | Meaning |
| --- | --- | --- |
| `PASS` | 0 | No limit is violated and no query count increased |
| `REGRESSION` | 1 | A limit is violated or a test regressed |
| `ERROR` | 2 | A file is missing or invalid, or the operation was refused |
| `INCONCLUSIVE` | 3 | Some tests could not be compared, and no other test regressed |

## Comparison rules

Tests are matched by module, class, method and parameter types. Invocations of parameterized tests are
matched by their position, because arguments may contain confidential data.

A test regressed if it executes more queries for at least one dataset size, or if it contains more N+1
queries. There is no tolerance. Timings are never compared.

A test is inconclusive if

- it is missing in the current report, failed or was aborted
- a dataset size of the baseline is missing
- a measurement is incomplete
- it ran on a different database product
- it changed between a scaling test and a test with limits

New tests and additional sizes are mentioned and do not affect the result. The same applies to changed limits
and to changed versions of Java, Spring Boot, Hibernate and JUnit.

## Example

This command measures a joined query and an implementation that looks up the customer of each order. It treats
the first as the baseline of the second:

```bash
./mvnw -q -pl examples/jdbc-quickstart -am -Prun-example -Dexample=ComparisonApplication verify
```

It prints the following comparison and writes both reports to `examples/jdbc-quickstart/target/comparison`:

```text
REGRESSED: com.example.shop.OrderRepository#findAll()
  Size 1: the number of queries increased from 1 to 2.
  Size 10: the number of queries increased from 1 to 11.
  Size 100: the number of queries increased from 1 to 101.
  Size 1000: the number of queries increased from 1 to 1001.
  The number of N+1 queries increased from 0 to 1.
  0 to 1000 x select name from customers where id = ?
  0 to 1 x select id, customer_id from orders order by id
  1 to 0 x select o.id, c.name from orders o join customers c on c.id = o.customer_id order by o.id
```

## JSON format

Reports and baselines share one format, which is described by a
[JSON schema](../queryslope-reporter/src/main/resources/me/batuhan/queryslope/reporter/report-v1.schema.json).
The `version` member is 1. Later releases may add members without changing the version, so ignore members you
do not know. Files with another version are rejected.

Statements are stored without literals and comments. Bind values, connection strings, exception messages and
test arguments are not part of a report. Table and column names are, so treat reports like source code.
