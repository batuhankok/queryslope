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

## Commits

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/). Include tests
and documentation with the change they belong to.
