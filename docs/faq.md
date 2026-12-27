# Questions and answers

## Can I use QuerySlope without Spring?

Yes. Wrap the data source with `QuerySlopeDataSource.wrap`. `queryslope-junit5` provides the annotations, and
`queryslope-jdbc` works without a test framework. The [JDBC example](../examples/jdbc-quickstart) uses it with
H2.

## Does it work with MyBatis, jOOQ or JdbcTemplate?

QuerySlope observes JDBC, so it sees the statements of every library that uses a wrapped data source. The test
suite covers JPA with Hibernate, `JdbcTemplate` and plain JDBC. Other libraries have not been tested.

## How is it different from Hibernate statistics?

Hibernate statistics are global to a session factory and count only the statements of Hibernate. QuerySlope
counts the statements of one thread during one measurement, whichever library executes them, and compares
several dataset sizes.

## Does it detect a fetch join that multiplies the rows?

Yes, with a limit. The number of queries does not change, so set `maxValuesPerRecord` in the
[scaling test](scaling-tests.md#rows-and-values). It requires version 1.1.0.

## Does it analyze execution plans?

No. QuerySlope counts and times statements. It does not explain them, and it does not suggest indexes.

## Does a slow query fail a test?

Not by default, because times depend on the machine. `QueryFindings.slow(measurement, threshold)` returns slow
statements for an explicit assertion.

## Can I use it in production?

Do not enable the dashboard in production. It has no login, and recording costs time on every query. The starter
does nothing until `queryslope.enabled` is set.

## How much time does it add?

See [Overhead](overhead.md) for measurements and how to repeat them.

## Does it send data anywhere?

No. Results are written to the build directory. The dashboard listens on the loopback address, and the HTML
report loads nothing from the network.

## Which sizes should I use?

`{1, 10, 100, 1000}` is a good start for most queries. Choose at least three sizes, with the largest at least
four times the smallest. Large fixtures usually take longer to create than to query.
