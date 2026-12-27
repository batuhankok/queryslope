# Scaling tests

`@QueryScalingTest` runs a test method once per dataset size and compares the recorded queries after the last
run.

## Write a fixture

The result depends on the fixture. A test with 1,000 orders of the same customer loads that customer once and
hides an N+1 problem.

- Create distinct related records for each record. If the count stops growing, the result is inconclusive.
- Start each size with the same data. Use `@Transactional` tests, which roll back, or delete the data in
  `@AfterEach`.
- Touch the relation in the measured code. A lazy relation that nobody reads executes no query.
- Assert on the number of returned rows, so that an empty result does not pass as an efficient one.
- Flush the persistence context before a fixture is read through JDBC in the same test method without a scope.
  `JdbcTemplate` does not trigger a flush.

Call the scope exactly once per size. Code outside the scope is not measured, so the fixture can be created in
the test method. A `@BeforeEach` method can also declare an `int` parameter to receive the size.

A web test with a real port has its own transaction on the server thread. It cannot see uncommitted data of
the test, and its queries are not measured.

## Growth

QuerySlope looks at the number of additional queries per additional record between neighboring sizes.

| Result | Rule |
| --- | --- |
| `CONSTANT` | Every size executes the same number of queries. |
| `BATCHED` | The count grows proportionally with less than 0.5 queries per record. |
| `LINEAR` | The count grows proportionally with at least 0.5 queries per record. |
| `SUPERLINEAR` | The rate reaches at least 0.5 and is more than 1.5 times the previous rate. |
| `INCONCLUSIVE` | No other rule applies. |

The classification needs at least three sizes above 0, and the largest must be at least four times the
smallest. Size 0 is reported but does not influence the result. Counts that decrease, stop growing or slow
down are inconclusive, and so are runs with a missing size.

![Growth chart of a failed scaling test](images/n-plus-one.png)

## N+1 queries

A `SELECT` is reported as N+1 if its own executions grow linearly or faster. Growth below 0.5 queries per
record is also reported if it exceeds 0.1 and the statement loads a single key.

Statements that load several keys at once are recognized by `in (?, ...)`, `any(?)` and
`array_contains(?, ...)`. They are accepted up to 0.5 queries per record, which allows batch fetching.
Writes are never reported as N+1. Limit them with `@MaxInserts` or `maxQueryGrowthRatio`.

Statements whose text was omitted cannot be told apart. If they grow linearly or faster, the test fails with a
message that an N+1 query cannot be ruled out.

`@NoNPlusOne` works on a single measurement and cannot see growth. It reports a `SELECT` that ran at least
`minRepetitions` times with as many different parameters. The default is 5. Repetition with identical
parameters is not reported, and neither are statements whose text was omitted.

## Rows and values

A query count does not show how much data a query returns. Since version 1.1.0, the message and the report also
contain the number of rows that were read, and the number of column values in these rows. A result with 500 rows
and 11 columns has 5,500 values.

The following numbers were measured with Hibernate 6.6 on H2, for authors with 7 other columns and 20 books each:

| | Queries for 200 authors | Rows for each author | Values for each author |
| --- | --- | --- | --- |
| `join fetch` | 1 | 20 | 220 |
| `@BatchSize(size = 25)` | 9 | 21 | 68 |

Both ways read about the same number of rows. The join repeats all columns of the author in each of them, so only
the number of values reveals it. Limit it with `maxValuesPerRecord`:

```java
@QueryScalingTest(sizes = {25, 100, 200}, maxValuesPerRecord = 68)
```

To choose the limit, run the test without one and read the number from the message or the report. For batch
fetching, it is the number of columns of the parent, plus the columns of the collection query times the number of
elements. In the example, this is 8 + 20 * 3 = 68. The limit needs an update when a column is added.

`maxRowsPerRecord` limits the rows and does not depend on the columns. It detects queries that join two
collections. An order with 3 items and 4 payments needs 12 rows in one query, but 8 rows with separate queries for
the orders, items and payments.

Both numbers are the difference between the largest and the smallest size above 0, divided by the difference in
size. Data that every size reads, such as settings, therefore does not count. The results of all statements are
added up.

## Policies

| Attribute | Default | Effect |
| --- | --- | --- |
| `failOnNPlusOne` | `true` | Fails if a statement is reported as N+1. |
| `failOnInconclusive` | `true` | Fails if the total number of queries cannot be classified. |
| `maxQueryGrowthRatio` | no limit | Limits the count of the largest size divided by the count of the smallest size above 0. Growth from zero queries exceeds every limit. |
| `maxRowsPerRecord` | no limit | Limits the [rows](#rows-and-values) that are read for each additional record. |
| `maxValuesPerRecord` | no limit | Limits the [column values](#rows-and-values) that are read for each additional record. |

Limits such as `@MaxQueries` apply to the scope of each size.

These results fail the test regardless of the policy:

- A size failed, did not run or did not use its scope.
- No size recorded a query.
- Other threads executed queries during a measurement.
- No data source is instrumented.

If all sizes are aborted by an assumption, the comparison is skipped. If only some are aborted, the result is
inconclusive.

Timings are shown in the message and never fail a test, because they depend on the machine. Use
`QueryFindings.slow(measurement, threshold)` to check them explicitly.

## Call sites

`@RecordCallSites` adds the application method that executed a statement to the message. It searches the
package of the test class, or the packages passed to the annotation, including subpackages. Up to five
locations are kept for each statement. No location is shown if the stack contains no class from these
packages. Recording walks the stack on every execution and increases the measured time.
