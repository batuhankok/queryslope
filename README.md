# QuerySlope

Know how your queries scale.

## Your tests pass with 10 records. What happens with 10,000?

QuerySlope counts the SQL statements that a piece of Java code executes. Wrap a `DataSource`, run the
code inside a measurement and assert on the result.

Version 1.0.0 is under development and has not been published to Maven Central. The current
code measures plain JDBC access. Spring Boot, JUnit and reporting support are not available yet.

## Run the example

The quickstart needs Java 17 or later and no database installation.

```bash
./mvnw -q -pl examples/jdbc-quickstart -am -Prun-example verify
```

It loads orders together with the customer name, once with a lookup per order and once with a join. The
output shows the number of executed queries:

```text
orders  lookup per order   join
     1                 2      1
    10                11      1
   100               101      1
  1000              1001      1
```

The code is in [examples/jdbc-quickstart](examples/jdbc-quickstart).

## Measure your own code

Install the snapshot into your local Maven repository with `./mvnw install`, then add the dependency:

```xml
<dependency>
  <groupId>me.batuhan.queryslope</groupId>
  <artifactId>queryslope-jdbc</artifactId>
  <version>1.0.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>
```

```java
DataSource observed = QuerySlopeDataSource.wrap(dataSource);
OrderRepository repository = new OrderRepository(observed);

Measurement measurement = QuerySlope.measure(() -> repository.findAllWithJoin());

assertThat(measurement.isComplete()).isTrue();
assertThat(measurement.executionCount(StatementCategory.SELECT)).isEqualTo(1);
```

Use `QuerySlope.capture` to keep the return value, or `QuerySlope.attempt` to measure code that is
expected to fail. Statements executed before or after the callback are not part of the result.

## What is measured

- An execution is one call to a JDBC `execute` method. A batch of 50 inserts is one execution with 50
  statements.
- Failed executions are counted. The result contains the exception type and SQLSTATE, but not the message.
- Statements are stored without literals, numbers and comments. Bind values are never recorded.
- SQL that cannot be redacted reliably is counted without its text. Text is retained most often on
  PostgreSQL and H2, whose quoting rules QuerySlope knows.
- Memory use is bounded. `Measurement.isTruncated()` reports dropped details. Counts stay exact.

## Limitations

- A measurement covers the thread that opened it. Queries on threads without a measurement make it
  incomplete, which `Measurement.isComplete()` reports.
- Queries that start on other threads after the callback returned are not detected.
- A data source that was not wrapped looks like code without queries.
- Execution time excludes fetching rows from the result set.
- Statements that fail while being prepared are not executions and are not counted.
- Statements reached by unwrapping a connection, or through `ResultSet.getStatement()`, are not observed.

## Build

```bash
./mvnw clean verify
```

The formatting check runs on Java 21 and later. Use `./mvnw spotless:apply` to format the sources.

## License

QuerySlope is available under the [Apache License 2.0](LICENSE).
