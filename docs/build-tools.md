# Maven and Gradle

The plugins offer the same operations as the [command line](command-line.md) and use the same code. None of
them runs the tests.

| Operation | Maven | Gradle |
| --- | --- | --- |
| Show the report in the browser | `queryslope:serve` | `queryslopeServe` |
| Combine the reports of all modules | `queryslope:report` | `queryslopeReport` |
| Accept the report as the baseline | `queryslope:baseline` | `queryslopeBaseline` |
| Compare with the baseline | `queryslope:compare` | `queryslopeCompare` |
| Check the limits and the baseline | `queryslope:check` | `queryslopeCheck` |

The check compares the report with `.queryslope/baseline.json` if the file exists. `compare` requires it and
ignores violated limits. Both write the result into the report, also if they fail the build. A regression, an
inconclusive comparison and an unusable file all fail the build. The message tells them apart.

## Maven

The plugin needs Maven 3.9 or later. Import the BOM to use one version for all modules, and bind the check to
the `verify` phase:

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>me.batuhan.queryslope</groupId>
      <artifactId>queryslope-bom</artifactId>
      <version>1.0.0-SNAPSHOT</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<build>
  <plugins>
    <plugin>
      <groupId>me.batuhan.queryslope</groupId>
      <artifactId>queryslope-maven-plugin</artifactId>
      <version>1.0.0-SNAPSHOT</version>
      <executions>
        <execution>
          <goals>
            <goal>check</goal>
          </goals>
        </execution>
      </executions>
    </plugin>
  </plugins>
</build>
```

Run the tests and look at the report:

```bash
./mvnw clean verify
```

```bash
./mvnw queryslope:serve
```

Accept the results as the baseline, or replace it after a review:

```bash
./mvnw queryslope:baseline -Dqueryslope.replace=true
```

| Property | Default | Goals |
| --- | --- | --- |
| `queryslope.reportFile` | `target/queryslope/report.json` | all except `report` |
| `queryslope.baselineFile` | `.queryslope/baseline.json` | all except `report` |
| `queryslope.replace` | `false` | `baseline` |
| `queryslope.serve` | `false` | `compare` |
| `queryslope.port` | `8000` | `serve`, `compare` |
| `queryslope.path` | `/queryslope` | `serve`, `compare` |
| `queryslope.outputDirectory` | `target/queryslope` | `report` |
| `queryslope.skip` | `false` | all |

In a build with several modules, each module has its own report and baseline. Projects with `pom` packaging
are skipped. Set the property `queryslope.skip` in modules without measured tests, because a missing report is
an error otherwise. `./mvnw queryslope:report` in the parent project combines the reports. After that,
`./mvnw queryslope:serve` shows them together.

## Gradle

The plugin is tested with Gradle 8.14 and 9.9 and supports the configuration cache.

```kotlin
plugins {
    java
    id("me.batuhan.queryslope") version "1.0.0-SNAPSHOT"
}

dependencies {
    testImplementation(platform("me.batuhan.queryslope:queryslope-bom:1.0.0-SNAPSHOT"))
    testImplementation("me.batuhan.queryslope:queryslope-spring-boot-test")
}

tasks.check {
    dependsOn(tasks.queryslopeCheck)
}
```

The same build in the Groovy DSL:

```groovy
plugins {
    id 'java'
    id 'me.batuhan.queryslope' version '1.0.0-SNAPSHOT'
}

dependencies {
    testImplementation platform('me.batuhan.queryslope:queryslope-bom:1.0.0-SNAPSHOT')
    testImplementation 'me.batuhan.queryslope:queryslope-spring-boot-test'
}

tasks.named('check') {
    dependsOn 'queryslopeCheck'
}
```

Run the tests, then the operation you need:

```bash
./gradlew check
```

```bash
./gradlew queryslopeServe --port 9000
```

```bash
./gradlew queryslopeBaseline --replace
```

`queryslopeCompare` has the options `--serve`, `--port` and `--path`. The `queryslope` block changes the
defaults:

```kotlin
queryslope {
    reportFile = layout.buildDirectory.file("queryslope/report.json")
    baselineFile = layout.projectDirectory.file(".queryslope/baseline.json")
    outputDirectory = layout.buildDirectory.dir("queryslope")
    port = 8000
    dashboardPath = "/queryslope"
}
```

Gradle stops before `queryslopeCheck` if a test fails. Run `./gradlew queryslopeCheck` afterwards to add the
comparison to the report. Test tasks are not stored in the build cache of projects that use the plugin, because
a cached task would not write a report. Tasks that are up to date keep the existing report.

`queryslopeReport` in the root project combines the reports of its subprojects. Apply the plugin there as well.

## Snapshots

Version 1.0.0 has not been published yet. Install the Maven artifacts first and the Gradle plugin second:

```bash
./mvnw install -DskipTests -DskipITs
```

```bash
cd queryslope-gradle-plugin && ./gradlew publishToMavenLocal -Pqueryslope.repository="$HOME/.m2/repository"
```

Gradle consumers then need `mavenLocal()` in the repositories of their `pluginManagement` block and their
dependencies.
