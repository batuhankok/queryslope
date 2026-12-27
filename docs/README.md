# QuerySlope documentation

Start with [Installation](installation.md), then write a [scaling test](scaling-tests.md) or
[limit the queries](annotations.md) of an existing test.

## Tests

- [Installation](installation.md): dependencies for Maven and Gradle, and which module to use
- [Annotations and scopes](annotations.md): query limits, and what exactly is measured
- [Scaling tests](scaling-tests.md): fixtures, growth rules, rows and policies
- [N+1 queries](n-plus-one.md): how to find and fix them, with measured results

## Reports

- [Reports](reports.md): files, configuration and the JSON format
- [Baselines](baselines.md): record results, and fail when the number of queries increases
- [Maven and Gradle](build-tools.md): configuration of the plugins
- [Command line](command-line.md): the executable JAR and its exit codes
- [Continuous integration](ci.md): examples for GitHub Actions, Jenkins and GitLab CI

## Development

- [Dashboard](dashboard.md): the queries of each request while an application runs

## Reference

- [Configuration](configuration.md): all settings in one place
- [Overhead](overhead.md): measured cost of recording queries
- [Limitations](limitations.md)
- [Troubleshooting](troubleshooting.md): failure messages and their causes
- [Questions and answers](faq.md)
