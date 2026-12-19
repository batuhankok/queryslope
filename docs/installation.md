# Installation

QuerySlope requires Java 17 or later. [Supported versions](../README.md#supported-versions) lists the tested
versions of Spring Boot, JUnit and Hibernate.

Version 1.0.0 has not been published yet. [Install a snapshot](#snapshots) before you follow these steps.

## Choose a module

| Use case | Module | Scope |
| --- | --- | --- |
| Tests of a Spring Boot application | `queryslope-spring-boot-test` | test |
| JUnit tests without Spring | `queryslope-junit5` | test |
| Measurements without a test framework | `queryslope-jdbc` | any |
| [Dashboard](dashboard.md) of a running Spring MVC application | `queryslope-spring-boot-starter` | runtime |

One dependency is sufficient. Each module brings the others it needs, and none of them brings Spring, Hibernate
or a JDBC driver into an application.

## Maven

```xml
<dependency>
  <groupId>me.batuhan.queryslope</groupId>
  <artifactId>queryslope-spring-boot-test</artifactId>
  <version>1.0.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>
```

Import `queryslope-bom` if you use more than one module, see [Maven and Gradle](build-tools.md#maven).

## Gradle

```kotlin
dependencies {
    testImplementation("me.batuhan.queryslope:queryslope-spring-boot-test:1.0.0-SNAPSHOT")
}
```

The [plugins](build-tools.md) are optional. Tests write their report without them.

## Check the setup

```java
@SpringBootTest
@EnableQuerySlope
@Transactional
class OrderServiceTest {

  @Autowired OrderService orderService;

  @Test
  @MaxQueries(0)
  void shouldFailBecauseQueriesAreRecorded() {
    orderService.findAll();
  }
}
```

This test has to fail with the number of queries that `findAll` executes. Replace the limit with that number,
or write a [scaling test](scaling-tests.md).

Without Spring, wrap the data source that the tested code uses:

```java
DataSource dataSource = QuerySlopeDataSource.wrap(originalDataSource);
```

Wrapping a data source twice returns the existing wrapper.

## Snapshots

Snapshots are not published. Install the Maven artifacts into your local repository, and the Gradle plugin
after them:

```bash
./mvnw install -DskipTests -DskipITs
```

```bash
cd queryslope-gradle-plugin && ./gradlew publishToMavenLocal -Pqueryslope.repository="$HOME/.m2/repository"
```

Gradle consumers then need `mavenLocal()` in the repositories of their `pluginManagement` block and their
dependencies.
