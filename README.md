# QuerySlope

Know how your queries scale.

## Your tests pass with 10 records. What happens with 10,000?

QuerySlope counts the SQL statements that your code executes during a test. It runs the same test with
growing datasets, reports how the number of queries changes and fails the test if a query repeats for each
record.

Version 1.0.0 is under development and has not been published to Maven Central or the Gradle Plugin Portal.

## Quick start with Spring Boot

Install the snapshot into your local Maven repository with `./mvnw install -DskipTests -DskipITs`, then add one
dependency next to `spring-boot-starter-test`:

```xml
<dependency>
  <groupId>me.batuhan.queryslope</groupId>
  <artifactId>queryslope-spring-boot-test</artifactId>
  <version>1.0.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>
```

```java
@SpringBootTest
@EnableQuerySlope
@Transactional
class OrderServiceTest {

  @Autowired OrderFixture fixture;
  @Autowired OrderService orderService;

  @QueryScalingTest(sizes = {1, 10, 100, 1000})
  @RecordCallSites
  void shouldLoadOrders(int size, QuerySlopeScope scope) {
    fixture.createOrders(size);

    List<OrderSummary> orders = scope.capture(() -> orderService.findAll()).value();

    assertThat(orders).hasSize(size);
  }
}
```

The test runs once per size. If `findAll` loads the customer of each order lazily, it fails with this
message. The output comes from the project's own integration test on PostgreSQL 17:

```text
Query scaling check failed for LazyLoadingCase.shouldLoadOrders

1 query repeats for each record (N+1).

    size   queries   selects  statements      ms
       1         2         2           2      41
      10        11        11          11       7
     100       101       101         101      39
    1000      1001      1001        1001     202

Growth: LINEAR. Each additional record costs about 1.00 queries.

N+1 query: select c1_0.id, c1_0.name from customers c1_0 where c1_0.id = ?
  executions by size: 1=1, 10=10, 100=100, 1000=1000
  Each additional record costs about 1.00 queries.
      at com.example.shop.OrderService.lambda$summarize$0(OrderService.java:31)
```

With a join fetch, the same test executes one query for every size and passes.
[Scaling tests](docs/scaling-tests.md) describes fixtures, growth rules and policies.

## Limit the queries of a test

```java
@Test
@MaxQueries(2)
@NoWrites
void shouldShowAnOrder() {
  orderService.find(orderId);
}
```

| Annotation | Fails the test if |
| --- | --- |
| `@MaxQueries(n)` | more than n JDBC executions ran |
| `@MaxSelects(n)`, `@MaxInserts(n)`, `@MaxUpdates(n)` | more than n executions of this kind ran |
| `@NoDeletes` | a `DELETE` ran |
| `@NoWrites` | a statement modified rows or the schema, or called a procedure |
| `@NoNPlusOne` | a `SELECT` ran at least five times with different parameters |

Annotations on a method replace the same annotation on the class. To measure only a part of a test, declare
a `QuerySlopeScope` parameter:

```java
@Test
void shouldRenameACustomer(QuerySlopeScope scope) {
  Measurement measurement = scope.measure(() -> customerService.rename(id, "New name"));

  QuerySlopeAssertions.assertThat(measurement).hasAtMostUpdates(1).hasNoDeletes();
}
```

## Reports and baselines

Each test run writes `report.html`, `report.json`, `summary.md`, `junit.xml` and `queries.csv` to
`target/queryslope`, or to `build/queryslope` with Gradle. The page opens without a server or network access.

A recorded baseline makes later runs report every additional query, also if no limit is violated. This
comparison of a join with a lookup per order comes from the [example project](examples/jdbc-quickstart):

```text
REGRESSED: com.example.shop.OrderRepository#findAll()
  Size 1: the number of queries increased from 1 to 2.
  Size 10: the number of queries increased from 1 to 11.
  Size 100: the number of queries increased from 1 to 101.
  Size 1000: the number of queries increased from 1 to 1001.
  The number of N+1 queries increased from 0 to 1.
```

[Reports and baselines](docs/reports.md) describes the files, the comparison rules and the configuration.

The Maven plugin, the Gradle plugin and the command line record baselines, check reports and show them in the
browser:

```bash
./mvnw clean verify queryslope:baseline
```

```bash
./mvnw queryslope:serve
```

- [Maven and Gradle](docs/build-tools.md) describes the configuration of both plugins.
- [Command line](docs/command-line.md) describes the executable JAR and its exit codes.
- [Continuous integration](docs/ci.md) contains examples for GitHub Actions, Jenkins and GitLab CI.

## Dashboard

`queryslope-spring-boot-starter` shows the queries of each request while a Spring MVC application runs on your
machine. It is inactive until a development profile enables it:

```yaml
queryslope:
  enabled: true
```

Open <http://localhost:8000/queryslope> to see the statements of a request, when they ran and which application
code caused them. [Dashboard](docs/dashboard.md) describes the configuration and what is recorded. Try it with
the [example application](examples/spring-boot-dashboard):

```bash
./mvnw -q -pl examples/spring-boot-dashboard -am -Prun-example -DskipTests verify
```

## What is measured

- Annotations measure the body of the test method. `@BeforeEach`, `@AfterEach` and the surrounding
  transaction are excluded. A scope measures only its callback.
- If a JPA persistence context is bound to the test transaction, it is flushed and cleared before a
  measurement, and the second-level cache is evicted. Entities of the fixture are detached afterwards.
- The persistence context is flushed again before the measurement ends, so that pending changes count.
- An execution is one call to a JDBC `execute` method. A batch of 50 inserts is one execution with 50
  statements.
- Failed executions are counted. The result contains the exception type and SQLSTATE, but not the message.
- Statements are stored without literals, numbers and comments. SQL that cannot be redacted reliably is
  counted without its text.
- Bind values are never stored. Salted hashes tell identical and different parameters apart while a
  measurement runs. Only the number of distinct combinations is reported.
- Memory use is bounded. `Measurement.isTruncated()` reports dropped details. Counts stay exact.

## Without Spring

Use `queryslope-junit5` with `QuerySlopeDataSource.wrap(dataSource)` for the same annotations, or
`queryslope-jdbc` without a test framework:

```java
DataSource observed = QuerySlopeDataSource.wrap(dataSource);
OrderRepository repository = new OrderRepository(observed);

Measurement measurement = QuerySlope.measure(() -> repository.findAllWithJoin());

assertThat(measurement.isComplete()).isTrue();
assertThat(measurement.executionCount(StatementCategory.SELECT)).isEqualTo(1);
```

The [quickstart](examples/jdbc-quickstart) runs this code without a database installation:

```bash
./mvnw -q -pl examples/jdbc-quickstart -am -Prun-example verify
```

## Supported versions

QuerySlope requires Java 17 or later. The test suite runs against these versions:

| Spring Boot | JUnit Jupiter | Hibernate |
| --- | --- | --- |
| 3.5.16 | 5.12.2 | 6.6.53 |
| 4.0.11 | 6.0.3 | 7.2.26 |
| 4.1.4 | 6.0.3 | 7.4.18 |
| 4.2.1 | 6.1.3 | 7.4.18 |

Spring Boot 3.5 reached the end of its open source support on June 30, 2026. The integration tests use
PostgreSQL 17 and H2.

## Limitations

- A measurement covers the thread that opened it. Queries on other threads, such as those of an embedded web
  server, make it incomplete, and all assertions fail. Queries that start after the measurement ended are not
  detected.
- Without `@EnableQuerySlope`, a data source that was not wrapped looks like code without queries. This is
  only detected if no data source was wrapped at all, or by a scaling test that records no query.
- `@EnableQuerySlope` replaces `DataSource` beans with wrappers. Inject them as `DataSource`, not as
  `HikariDataSource`.
- The dashboard supports Spring MVC, but not Spring WebFlux. Queries of asynchronous requests are recorded only
  until the request leaves its first thread.
- Execution time excludes fetching rows from the result set.
- Statements that fail while being prepared are not executions and are not counted.
- Statements reached by unwrapping a connection, or through `ResultSet.getStatement()`, are not observed.
- Spring can pass the transaction of a running test on to threads that JUnit starts for parallel tests. Those
  tests then fail with "Cannot start new transaction without ending existing transaction". This also happens
  without QuerySlope.

## Build

```bash
./mvnw clean verify
```

[Contributing](CONTRIBUTING.md) describes the requirements and the build of the Gradle plugin.

## License

QuerySlope is available under the [Apache License 2.0](LICENSE).
