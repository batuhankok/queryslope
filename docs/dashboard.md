# Dashboard

The dashboard shows the queries of each request while you use an application on your machine. It is meant for
development. Do not enable it in production.

![Overview of the dashboard](images/dashboard.png)

## Setup

Add the starter to a Spring Boot application that uses Spring MVC:

```xml
<dependency>
  <groupId>me.batuhan.queryslope</groupId>
  <artifactId>queryslope-spring-boot-starter</artifactId>
  <version>1.0.0-SNAPSHOT</version>
</dependency>
```

The starter does nothing until it is enabled. No data source is wrapped, no filter is registered and no port
is opened. Enable it in a profile that only developers use, for example in `application-local.yml`:

```yaml
queryslope:
  enabled: true
  slow-query-threshold: 50ms
  history-size: 100
  server:
    port: 8000
    path: /queryslope
```

Start the application with `--spring.profiles.active=local` and open <http://localhost:8000/queryslope>. The
address is also written to the log. The [example application](../examples/spring-boot-dashboard) uses this
file:

```bash
./mvnw -q -pl examples/spring-boot-dashboard -am -Prun-example -DskipTests verify
```

Open <http://localhost:8080/orders> for a list that loads each customer separately, and
<http://localhost:8080/orders/joined> for the same list with one query. Select both requests in the dashboard
to compare them. Press Ctrl+C to stop the application.

![Comparison of two requests](images/request-comparison.png)

## Configuration

| Property | Default | Description |
| --- | --- | --- |
| `queryslope.enabled` | `false` | Records requests and starts the dashboard |
| `queryslope.server.port` | `8000` | Port on the loopback address. 0 selects any free port |
| `queryslope.server.path` | `/queryslope` | Path of the dashboard |
| `queryslope.history-size` | `200` | Number of requests to keep in memory |
| `queryslope.slow-query-threshold` | `100ms` | Duration from which a query is reported as slow |
| `queryslope.min-repetitions` | `5` | Executions of a query in one request from which it counts as repeated |
| `queryslope.application-packages` | packages of the application | Packages that are searched for the code that executed a query |
| `queryslope.report-file` | not set | A `report.json` file to show next to the requests |
| `queryslope.baseline-file` | not set | A baseline or an earlier report to compare the report with |

If the port is in use, the application starts without the dashboard and logs a warning. In this case no
requests are recorded.

## What is recorded

![Queries of one request on a timeline](images/timeline.png)

A request consists of its method, the template of its route, the status, the time it took and the measurement
of its queries. Statements are stored without literals, as described in
[Annotations and scopes](annotations.md#what-is-stored).

- Paths, query parameters, headers, cookies and bodies are not recorded. `/orders/42` appears as
  `/orders/{id}`, and a request without a matching route as "(no matching route)". Spring MVC assigns the
  route `/**` to paths that it looks up as static resources.
- The measurement starts in a filter that runs before most other filters, and ends when the response leaves
  it. Error pages are not included.
- The timeline shows the time inside JDBC `execute` calls. The time between them is not attributed to
  application code, because it also contains reading rows, rendering and waiting for a connection.
- Exceptions are recorded with their type, but without their message.
- The history is kept in memory only. The oldest requests are dropped when `history-size` is reached, or
  earlier if their SQL exceeds about 32 MB. Each request keeps the details of up to 500 queries and 100
  different statements. Counts stay exact beyond that.

Findings are hints. A query that ran at least `min-repetitions` times with different parameters is reported
as a suspected N+1 query. [Scaling tests](scaling-tests.md) confirm whether the number of queries really
grows with the data.

## Asynchronous requests

A measurement covers the thread that handles a request. If a controller returns a `Callable`,
`DeferredResult` or streaming response, the request is labelled "Asynchronous". Its queries are a lower
bound and its final status is unknown.

Queries on threads without a request, for example of a scheduled task, are not assigned to a request. If they
run at the same time, the request shows their number, because they may have been started by it.

Spring WebFlux is not supported. The starter stays inactive in reactive applications.

## Access

The server listens on the loopback address only, and this cannot be changed. It also rejects requests with
another host name or from another origin, so that web pages in the same browser cannot read the data. There is
no login. Every user and process of the same machine can open the dashboard.

To use it with an application on another machine, forward the port:

```bash
ssh -L 8000:localhost:8000 user@host
```

In a container, the dashboard is reachable from inside the container only. Publishing the port is not
sufficient.

## Reports without an application

Show the report of a test run with `./mvnw queryslope:serve`, `./gradlew queryslopeServe` or
`queryslope serve target/queryslope/report.json`. [Maven and Gradle](build-tools.md) and
[Command line](command-line.md) describe the options.

`DashboardServer` in `queryslope-server` provides the same server in Java:

```java
DashboardServer server =
    DashboardServer.start(
        DashboardServer.DEFAULT_PORT,
        DashboardServer.DEFAULT_PATH,
        DashboardContent.ofReport(
            Path.of("target/queryslope/report.json"),
            Optional.of(Path.of(".queryslope/baseline.json"))));
```

The files are read again when the page is reloaded. The server runs until `close` is called.

## Keyboard

Press `/` to move to the search field. Charts can be focused and read with the arrow keys. Column headers sort
the tables.
