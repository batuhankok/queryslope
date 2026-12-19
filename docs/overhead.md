# Overhead

Recording queries takes time on every JDBC execution. These figures show how much, for a loop that loads 100
customers by their primary key with one query each, the pattern of an N+1 problem. The table contains the
average time of one query in microseconds, with the 99.9% confidence interval:

| Data source | H2 in memory | PostgreSQL 17 in a container |
| --- | --- | --- |
| Not wrapped | 0.63 ± 0.01 | 76.1 ± 0.7 |
| Wrapped, no measurement active | 1.01 ± 0.01 | 79.8 ± 1.3 |
| Measured | 3.21 ± 0.04 | 84.6 ± 2.8 |
| Measured with call sites | 6.92 ± 0.13 | 92.4 ± 2.7 |

Measuring added about 2.6 microseconds to each query with H2, and 6.3 with call sites. With PostgreSQL, the
time of a query includes a network round trip to the container, and the added 8.5 microseconds were 11% of it.
The share is smaller for queries that take longer.

H2 shows the cost more clearly, because the query itself takes less than a microsecond. Do not expect these
ratios in an application.

## Method

- JMH 1.37 in average time mode with 3 forks, each with 5 warmup and 5 measurement iterations of one second
- Temurin 17 on an Apple M2 with 8 GB of memory and macOS 27.2, with other desktop programs running
- HikariCP with one connection, and one thread
- One measurement for each loop of 100 queries
- PostgreSQL 17 in a container of OrbStack on the same machine

The figures do not cover the memory of a measurement, concurrent measurements or the writing of reports.

## Repeat the measurement

```bash
./mvnw -pl benchmarks -am -DskipTests -DskipITs -Prun-benchmarks verify
```

The [source](../benchmarks/src/main/java/me/batuhan/queryslope/benchmarks/RecordingOverhead.java) takes about
five minutes and needs a container runtime. The results are also written to `benchmarks/target/results.json`.
