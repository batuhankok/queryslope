<img src="queryslope-ui/src/main/resources/me/batuhan/queryslope/ui/icon.svg" width="96" alt="">

# QuerySlope

Know how your queries scale.

[![CI](https://github.com/batuhankok/queryslope/actions/workflows/ci.yml/badge.svg)](https://github.com/batuhankok/queryslope/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

## Your tests pass with 10 records. What happens with 10,000?

QuerySlope counts the SQL statements that your code executes during a test. It runs the same test with
growing datasets, reports how the number of queries changes and fails the test if a query repeats for each
record.

![A failed scaling test with the number of queries for 1 to 1,000 records](docs/images/n-plus-one.png)

## Quick start with Spring Boot

Add one dependency next to `spring-boot-starter-test`:

```xml
<dependency>
  <groupId>me.batuhan.queryslope</groupId>
  <artifactId>queryslope-spring-boot-test</artifactId>
  <version>1.1.0</version>
  <scope>test</scope>
</dependency>
```

Create the records for each size, and measure only the call you are interested in. `@RecordCallSites` adds the
line of code that caused a query:

```java
@SpringBootTest
@EnableQuerySlope
@Transactional
class OrderServiceTest {

  @Autowired OrderFixture fixture;
  @Autowired OrderService orderService;

  @QueryScalingTest(sizes = {1, 10, 100, 1000})
  @RecordCallSites
  void shouldListOrdersWithOneQuery(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    List<OrderSummary> orders = scope.capture(() -> orderService.list()).value();

    assertThat(orders).hasSize(size);
  }
}
```

The test runs once per size and compares the results. It fails if `list` loads the customer of each order
lazily, and the message names the query and its origin:

```text
1 query repeats for each record (N+1).

    size   queries   selects  statements      rows    values      ms
       1         2         2           2         2         6      34
      10        11        11          11        20        60       8
     100       101       101         101       200       600      36
    1000      1001      1001        1001      2000      6000     142

N+1 query: select c1_0.id, c1_0.name from customers c1_0 where c1_0.id = ?
      at me.batuhan.queryslope.examples.jpa.OrderService.summarize(OrderService.java:41)
```

This is an excerpt from the output of the [JPA example](examples/jpa-postgresql) on PostgreSQL 17.
With a `join fetch`, `list` needs one query for every size and the test passes.

[Installation](docs/installation.md) covers Gradle and projects without Spring.
[Scaling tests](docs/scaling-tests.md) describes fixtures, growth rules and policies, and
[N+1 queries](docs/n-plus-one.md) shows how to fix them.

## Limit the queries of a test

```java
@Test
@MaxQueries(2)
@NoWrites
void shouldShowAnOrder() {
  orderService.find(orderId);
}
```

There are also `@MaxSelects`, `@MaxInserts`, `@MaxUpdates`, `@NoDeletes` and `@NoNPlusOne`.
[Annotations and scopes](docs/annotations.md) describes them and what exactly is measured.

## Detect joins that read too much

A `join fetch` of a collection needs one query, but repeats the columns of the parent for each element. Since
version 1.1.0, a scaling test can limit the column values that are read for each additional record:

```java
@QueryScalingTest(sizes = {25, 100, 200}, maxValuesPerRecord = 68)
```

This is the result for authors with 20 books each, loaded with a `join fetch` on H2:

```text
Expected at most 68.00 values for each additional record but read 220.00.

    size   queries   selects  statements      rows    values      ms
      25         1         1           1       500      5500     141
     100         1         1           1      2000     22000      29
     200         1         1           1      4000     44000      25

Growth: CONSTANT. The count stayed at 1 from size 25 to 200.
Each additional record reads 20.00 rows with 220.00 values.
```

Batch fetching reads 68 values for each author and passes. [Rows and values](docs/scaling-tests.md#rows-and-values)
explains the numbers.

## Detect regressions

Each test run writes a [report](docs/reports.md) to `target/queryslope`, or to `build/queryslope` with Gradle.
`report.html` opens without a server or network access. With the
[Maven plugin](docs/build-tools.md#maven), record a [baseline](docs/baselines.md) to fail the build when the
number of queries increases, even if no limit is violated:

```bash
./mvnw clean verify queryslope:baseline
```

There is also a [Gradle plugin](docs/build-tools.md#gradle) and a [command line](docs/command-line.md). The
[examples for CI servers](docs/ci.md) cover GitHub Actions, Jenkins and GitLab CI.

<details>
<summary>Comparison with a baseline</summary>

![A regression in the report, with the statements that were added and removed](docs/images/regressions.png)

</details>

<details>
<summary>The same check on the command line</summary>

![Output of queryslope check for a report with a regression](docs/images/terminal.png)

</details>

## Dashboard

`queryslope-spring-boot-starter` shows the queries of each request while a Spring MVC application runs on your
machine. It is inactive until a development profile enables it:

```yaml
queryslope:
  enabled: true
```

![Overview of the recorded requests](docs/images/dashboard.png)

[Dashboard](docs/dashboard.md) describes the configuration and what is recorded. Try it with the
[example application](examples/spring-boot-dashboard), then open <http://localhost:8080/orders> and
<http://localhost:8000/queryslope>:

```bash
./mvnw -q -pl examples/spring-boot-dashboard -am -Prun-example -DskipTests verify
```

<details>
<summary>More screenshots</summary>

Request history:

![List of requests with their queries, times and findings](docs/images/requests.png)

Timeline of a request:

![Queries of one request on a timeline, and a suspected N+1 query](docs/images/timeline.png)

Comparison of two requests:

![The same list of orders with 26 queries and with one query](docs/images/request-comparison.png)

Dark theme:

![Overview of the recorded requests in the dark theme](docs/images/dashboard-dark.png)

</details>

## Privacy

Statements are stored without literals, numbers and comments, and bind values are never stored. SQL that cannot
be redacted reliably is counted without its text. Nothing is sent to a service. Table, column and class names
are part of the reports.

## Supported versions

QuerySlope requires Java 17 or later. The test suite runs against these versions:

| Spring Boot | JUnit Jupiter | Hibernate |
| --- | --- | --- |
| 3.5.16 | 5.12.2 | 6.6.53 |
| 4.0.11 | 6.0.3 | 7.2.26 |
| 4.1.4 | 6.0.3 | 7.4.18 |
| 4.2.1 | 6.1.3 | 7.4.18 |

Spring Boot 3.5 reached the end of its open source support on June 30, 2026. The integration tests use
PostgreSQL 17 and H2. The plugins are tested with Maven 3.9 and 3.10, and with Gradle 8.14 and 9.9.

Read the [limitations](docs/limitations.md) before you rely on a result. A measurement covers one thread, and
queries on other threads make it incomplete.

## Documentation and examples

- [All guides](docs/README.md), including [troubleshooting](docs/troubleshooting.md) and the measured
  [overhead](docs/overhead.md)
- [JPA example](examples/jpa-postgresql): scaling tests with Testcontainers, batch fetching and limits
- [JDBC example](examples/jdbc-quickstart): measurements without Spring or a test framework
- [Dashboard example](examples/spring-boot-dashboard): a Spring Boot application with an N+1 query

## Contributing

[Contributing](CONTRIBUTING.md) describes the build. Report vulnerabilities as described in the
[security policy](SECURITY.md). [Changelog](CHANGELOG.md) lists the changes of each release.

## License

QuerySlope is available under the [Apache License 2.0](LICENSE).
