# Limitations

## Threads

A measurement covers the thread that opened it. Queries on other threads, such as those of an embedded web
server, a parallel stream or an `@Async` method, are noticed but not assigned. The measurement is then
incomplete, and all assertions fail. Queries that start after the measurement ended are not detected.

`MeasurementAssert.allowingIncompleteMeasurement()` accepts such a measurement explicitly. Its counts are a
lower bound.

Spring can pass the transaction of a running test on to threads that JUnit starts for parallel tests. Those
tests then fail with "Cannot start new transaction without ending existing transaction". This also happens
without QuerySlope.

## Data sources

- Only wrapped data sources are measured. `@EnableQuerySlope` wraps all `DataSource` beans. Connections from
  `DriverManager` are never measured.
- Without `@EnableQuerySlope`, a data source that was not wrapped looks like code without queries. This is only
  detected if no data source was wrapped at all, or by a scaling test that records no query.
- `@EnableQuerySlope` replaces `DataSource` beans with wrappers. Inject them as `DataSource`, not as
  `HikariDataSource`.
- Statements reached by unwrapping a connection, or through `ResultSet.getStatement()`, are not observed.
- R2DBC and other drivers that do not use JDBC are not supported.

## Counts and times

- Version 1.0 does not count rows. Later versions count rows and values, but a join that repeats data fails a test
  only with a [limit](scaling-tests.md#rows-and-values). An assertion on the size of the list does not reveal it,
  because Hibernate 6 and later remove the duplicate parents.
- A row counts when it is read with `ResultSet.next()`. Generated keys, cursors returned by stored procedures and
  other ways to move through a scrollable result are not counted.
- The number of values does not consider their length. A repeated long text counts as much as a repeated number.
- Execution time covers the JDBC `execute` call. Fetching rows from the result set is not included.
- Statements that fail while being prepared are not executions and are not counted.
- A stored procedure is one execution, whatever it does in the database.
- Times depend on the machine and never fail a scaling test or a comparison.

## SQL text

Redaction is conservative. Statements with syntax that is not recognized are counted without their text. They
cannot be told apart, so a repeated statement of this kind cannot be identified as an N+1 query.

Table, column and class names are kept. Treat reports like source code.

## N+1 detection

- The result depends on the [fixture](scaling-tests.md#write-a-fixture). Records that share a related record
  hide the problem.
- `@NoNPlusOne` and the dashboard see one measurement. They report repetition, not growth, and can be wrong in
  both directions. A scaling test confirms the growth.
- Growth that appears only beyond the largest size is not seen.

## Dashboard

- Spring MVC is supported, Spring WebFlux is not.
- Queries of asynchronous requests are recorded only until the request leaves its first thread.
- It is meant for development on one machine and has no login.

## Tested environments

[Supported versions](../README.md#supported-versions) lists what the test suite covers. The integration tests
use PostgreSQL 17 and H2. Other databases with a JDBC driver have not been tested.
