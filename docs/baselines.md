# Baselines

A baseline is a reviewed report that later runs are compared with. It makes additional queries visible, also if
no limit is violated.

## Record a baseline

Run all tests from a clean build directory, then accept the result with one of these commands:

```bash
./mvnw clean verify queryslope:baseline
```

```bash
./gradlew clean test queryslopeBaseline
```

```bash
queryslope baseline target/queryslope/report.json
```

Keep the baseline in `.queryslope/baseline.json` and commit it. It contains redacted statements
and the numbers of queries, rows and values, but no timings, timestamps or source locations. Recording the same
results again does not change the file.

Updating an existing baseline requires an explicit option, `-Dqueryslope.replace=true` or `--replace`. Review
the difference in the pull request like any other change.

Run the check on every build, see [Maven and Gradle](build-tools.md).

## Operations

`ReportOperations` in `queryslope-reporter` provides the operations of the plugins and the command line in
Java:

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

![Regressions in the report](images/regressions.png)

Tests are matched by module, class, method and parameter types. Invocations of parameterized tests are
matched by their position, because arguments may contain confidential data.

A test regressed if it executes more queries for at least one dataset size, or if it contains more N+1
queries. There is no tolerance. Timings, rows and values are never compared.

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
