# Reports

Every test run writes a report of the measured tests, whether they pass or fail. A reviewed report can serve as
the [baseline](baselines.md) of later runs.

## Files

The report is written to `target/queryslope` in Maven projects and to `build/queryslope` in Gradle projects:

| File | Content |
| --- | --- |
| `report.html` | A page that opens without a server or network access |
| `report.json` | All results in a versioned format |
| `summary.md` | A short summary for pull requests and job pages |
| `junit.xml` | Violated limits and regressions in the XML format that CI servers read for JUnit results |
| `comparison.json` | The comparison with the baseline, if there was one |
| `queries.csv` | One row per measurement |
| `results/` | One file per test, from which the report is assembled |

Each test has its own file in `results`, so parallel tests and forks do not overwrite each other. Every test
process assembles the report when it ends, and the last one writes the complete report. Results of deleted or
renamed tests remain until the build directory is cleaned, so run `clean` before recording or checking a
baseline.

A test appears in the report if it has limits, is a `@QueryScalingTest` or uses a `QuerySlopeScope`
parameter. For a test with limits, the report contains the measurement of the whole method.

The report distinguishes two kinds of failed tests. A violated limit is a failure in `junit.xml`. A test that
failed for any other reason is an error, because its queries could not be analyzed. Only the exception type of
such a test is recorded.

[Configuration](configuration.md#junit-configuration-parameters) describes how to change the directory or turn
reports off.

## JSON format

Reports and baselines share one format, which is described by a
[JSON schema](../queryslope-reporter/src/main/resources/me/batuhan/queryslope/reporter/report-v1.schema.json).
The `version` member is 1. Later releases may add members without changing the version, so ignore members you
do not know. Files with another version are rejected.

Statements are stored without literals and comments. Bind values, connection strings, exception messages and
test arguments are not part of a report. Table and column names are, so treat reports like source code.
