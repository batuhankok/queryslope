# Troubleshooting

## No data source is instrumented, so no queries could be recorded

The tested code uses a data source that QuerySlope did not wrap. Add `@EnableQuerySlope` to the test class, or
wrap the data source with `QuerySlopeDataSource.wrap` if the test does not use Spring. Data sources that are
created inside application code, and not as a bean, have to be wrapped there.

## The measurement is incomplete

Another thread executed queries while the test was measured. Common causes are:

- A test with `webEnvironment = RANDOM_PORT` calls the application through HTTP. Call the service directly, or
  use `MockMvc`, which handles the request on the test thread.
- The measured code starts tasks or parallel streams. Measure the part that runs in the task.
- A scheduled task or another test runs at the same time. Disable the task in tests, and run tests with the
  same data source one after another.

## A @QueryScalingTest must measure exactly once for each size

The test method did not call its `QuerySlopeScope`, or called it more than once. Combine the measured code in
one callback.

## The growth is inconclusive

The message contains the reason.

- "The count grew at first but not between the two largest sizes." Usually the records of the fixture share
  related records. Create distinct ones.
- "The largest size must be at least 4 times the smallest size." Choose sizes that are further apart.
- "The count started to grow only at the largest size." Add a larger size.

Set `failOnInconclusive = false` if the growth is irregular for a good reason, and use `maxQueryGrowthRatio` to
limit it.

## An N+1 query is not reported

- Check that the measured code reads the lazy relation. Mapping the entities to a response outside the scope is
  not measured.
- Check that every record has its own related record.
- `@NoNPlusOne` needs at least five distinct related records by default.

## Entities are detached after the measurement started

The persistence context is cleared before a measurement, so that cached entities cannot hide queries. Read the
entity again inside the measured code, or pass its ID.

## A bean of type HikariDataSource is missing

`@EnableQuerySlope` replaces `DataSource` beans with wrappers. Inject `DataSource` and call
`unwrap(HikariDataSource.class)`.

## There is no report to write

No measured test has run, or the report was written to another directory. A test appears in the report if it
has limits, is a `@QueryScalingTest` or uses a `QuerySlopeScope` parameter. See
[Configuration](configuration.md#junit-configuration-parameters).

## The report contains tests that no longer exist

Results remain until the build directory is cleaned. Run `clean` before the tests.

## The baseline cannot be recorded on a CI server

This is intended. Record the baseline on your machine, review the difference and commit the file.

## The QuerySlope dashboard was not started

The port is in use. Stop the other program, or set `queryslope.server.port`. The value 0 selects any free
port, and the address is written to the log.

## The dashboard shows no requests

Check that the profile that sets `queryslope.enabled` is active. The log contains the address of the dashboard
when the application starts. Requests of Spring WebFlux applications are not recorded.

## Docker is not available

The integration tests of this repository start PostgreSQL in a container. Use `-DskipITs` without a container
runtime. Consumers of QuerySlope do not need containers.

## Failed to validate Maven distribution SHA-256

Without the `unzip` command, the Maven Wrapper downloads the `.tar.gz` file of Maven, whose checksum differs
from that of the `.zip` file in `.mvn/wrapper/maven-wrapper.properties`. This happens in minimal container
images. Install `unzip` there instead of removing the checksum.
