# Overhead

Recording queries takes time on every JDBC execution. These figures show how much, for a loop that loads 100
customers by their primary key with one query each, the pattern of an N+1 problem. The table contains the
average time of one query in microseconds, with the 99.9% confidence interval:

| Data source | H2 in memory | PostgreSQL 17 |
| --- | --- | --- |
| Not wrapped | 0.64 ± 0.05 | 26.1 ± 0.2 |
| Wrapped, no measurement active | 1.00 ± 0.01 | 27.0 ± 0.1 |
| Measured | 3.34 ± 0.04 | 29.4 ± 0.2 |
| Measured with call sites | 7.24 ± 0.10 | 35.7 ± 0.4 |

Measuring added about 2.7 microseconds to each query with H2, and 6.6 with call sites. With PostgreSQL, the
added 3.4 microseconds were 13% of the query time. The share is smaller for queries that take longer, and for
databases that are reached over a network.

H2 shows the cost more clearly, because the query itself takes less than a microsecond. Do not expect these
ratios in an application.

## Rows

While a measurement is active, each row that is read is counted. This is the average time of one row in
nanoseconds, for a query that returns 10,000 rows with 2 columns:

| Data source | H2 in memory | PostgreSQL 17 |
| --- | --- | --- |
| Not wrapped | 10.8 ± 0.3 | 145.3 ± 0.6 |
| Measured | 29.0 ± 0.4 | 155.5 ± 0.5 |

Counting added 10 to 18 nanoseconds to each row, which is less than 0.2 milliseconds for all 10,000 rows. Rows
are not counted without an active measurement.

## Method

- JMH 1.37 in average time mode with 3 forks, each with 5 warmup and 5 measurement iterations of one second
- Temurin 17 on an Apple M2 with 8 GB of memory and macOS 27.2, with other desktop programs running
- HikariCP with one connection, and one thread
- One measurement for each loop of 100 queries, or for the query that returns 10,000 rows
- PostgreSQL 17.12 on the same machine without a container, connected through TCP

The figures were measured with version 1.1.0. They do not cover the memory of a measurement, concurrent
measurements or the writing of reports.

## Repeat the measurement

```bash
./mvnw -pl benchmarks -am -DskipTests -DskipITs -Prun-benchmarks verify
```

The [source](../benchmarks/src/main/java/me/batuhan/queryslope/benchmarks/RecordingOverhead.java) takes about
six minutes and needs a container runtime. It starts PostgreSQL in a container, which can make each query slower
than in the table. The results are also written to `benchmarks/target/results.json`.
