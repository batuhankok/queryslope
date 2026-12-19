# Contributing

## Build

The build needs a JDK 17 or later and a container runtime for PostgreSQL:

```bash
./mvnw clean verify
```

Add `-DskipITs` to build without containers. This also skips the test projects of the Maven plugin. Select
another Spring Boot version with `-Dspring-boot.version=4.2.1`.

The formatting check runs on Java 21 and later. Use `./mvnw spotless:apply` to format the sources, including
those of the Gradle plugin.

## Gradle plugin

The Gradle plugin is a separate build that takes the Maven artifacts from a directory. Publish them before you
run its tests, and again after each change to the Maven modules:

```bash
./mvnw deploy -DskipTests -DskipITs -Dmaven.install.skip=true -DaltDeploymentRepository=local::file:$PWD/target/repository
```

```bash
cd queryslope-gradle-plugin && ./gradlew build
```

The tests download Gradle 8.14 in addition to the version of the wrapper.

This script runs the command line and both plugins in new projects and requires equal results:

```bash
scripts/verify-consumers.sh target/repository queryslope-gradle-plugin/build/repository
```

## Screenshots

The images in `docs/images` are captured by a script, which is not part of the build. Run it after a visible
change of the dashboard. It needs Node.js 22 or later and downloads Playwright with Chromium:

```bash
./mvnw -pl queryslope-cli -am package -DskipTests
```

```bash
cd scripts/screenshots && npm ci && npx playwright install chromium && npm run capture
```

The data comes from `scripts/screenshots/fixtures`, which contains results of the example projects. The
terminal image shows the output of the command at that moment. Fonts differ between operating systems, so
commit only images whose content changed.

## Benchmarks

`benchmarks` measures the [overhead](docs/overhead.md) of recording queries. It takes about five minutes:

```bash
./mvnw -pl benchmarks -am -DskipTests -DskipITs -Prun-benchmarks verify
```

## Commits

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/). Include tests
and documentation with the change they belong to.
