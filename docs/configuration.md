# Configuration

QuerySlope works without configuration in tests. Each kind of setting has its own place:

| Setting | Where |
| --- | --- |
| Limits, dataset sizes and growth policies | Annotations, see [Annotations and scopes](annotations.md) and [Scaling tests](scaling-tests.md#policies) |
| Reports of a test run | JUnit configuration parameters, see below |
| Files and the port used by the build tools | [Maven properties](build-tools.md#maven) and the [`queryslope` block](build-tools.md#gradle) |
| Dashboard of a running application | [Spring Boot properties](dashboard.md#configuration) |

## JUnit configuration parameters

| Parameter | Default | Meaning |
| --- | --- | --- |
| `queryslope.report.enabled` | `true` | Whether to write a report |
| `queryslope.report.directory` | build directory | The directory for the report |
| `queryslope.module` | empty | A prefix for test IDs, required to merge reports of modules that contain the same test |

Set them for all tests of a module in `src/test/resources/junit-platform.properties`:

```properties
queryslope.module=orders
```

Maven passes properties of the command line on to the tests:

```bash
./mvnw verify -Dqueryslope.report.enabled=false
```

Gradle needs an entry in the build file:

```kotlin
tasks.test {
    systemProperty("queryslope.module", "orders")
}
```

Without a Maven or Gradle build file next to the compiled tests or in the working directory, no report is
written unless a directory is configured.

## Limits of a measurement

Code that uses `queryslope-jdbc` directly can change how much detail a measurement keeps, and record the
application code of each statement:

```java
CaptureOptions options =
    CaptureOptions.DEFAULT
        .withLimits(new CaptureLimits(1_000, 100, 2_000))
        .withCallSitesIn("com.example.shop");

Measurement measurement = QuerySlope.measure(options, () -> orderService.findAll());
```

The three numbers are the execution details, the different statements and the characters of each statement.
Counts stay exact if a limit is reached.
