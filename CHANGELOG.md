# Changelog

Versions follow [Semantic Versioning](https://semver.org/spec/v2.0.0.html). Public classes whose Javadoc says that
they are not intended for applications are excluded and may change in any release.

## 1.1.0 - 2026-12-27

- Count the rows and column values that are read from query results, and show them for each dataset size and
  statement
- Limit them for each additional record with `maxRowsPerRecord` and `maxValuesPerRecord` of `@QueryScalingTest`.
  This detects a `join fetch` that repeats the parent for each element of a collection

Upgrading from 1.0:

- Change the version. Reports and baselines of version 1.0 remain valid, and no test fails because of rows or values
  without a limit.
- Results of measured queries are wrapped to count their rows. Use `unwrap` instead of a cast to reach a driver
  class.
- `queries.csv` has two additional columns at the end, `rows` and `values`.

## 1.0.0 - 2026-12-19

The first release.

- Measure the SQL executions of a callback through JDBC, isolated by thread, with redacted statements
- Limit queries with JUnit annotations and fluent assertions
- Compare the number of queries for growing datasets with `@QueryScalingTest`, and detect N+1 queries
- Instrument the data sources of Spring Boot tests with `@EnableQuerySlope`
- Write reports as HTML, JSON, Markdown, CSV and JUnit XML
- Compare reports with a reviewed baseline
- Show the queries of live requests of Spring MVC applications in a local dashboard
- Record, check and show reports with the command line, Maven and Gradle
