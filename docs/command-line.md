# Command line

The command line is an executable JAR without dependencies. It needs Java 17 or later and works with the
reports of any build.

## Installation

Each [GitHub release](https://github.com/batuhankok/queryslope/releases) contains the JAR and its checksum.
There is no release yet. Build the JAR from the sources until then:

```bash
./mvnw -pl queryslope-cli -am package -DskipTests
```

The result is in `queryslope-cli/target`. To call it as `queryslope`, put a launcher
into a directory of your `PATH`. On Linux and macOS, save this file as `queryslope` and make it executable
with `chmod +x queryslope`:

```sh
#!/bin/sh
exec java -jar "$HOME/tools/queryslope-cli-1.0.0-SNAPSHOT.jar" "$@"
```

On Windows, save this file as `queryslope.cmd`:

```bat
@java -jar "%USERPROFILE%\tools\queryslope-cli-1.0.0-SNAPSHOT.jar" %*
```

## Commands

Show a report in the browser until you press Ctrl+C:

```bash
queryslope serve target/queryslope/report.json --port 9000
```

Accept a report as the baseline in `.queryslope/baseline.json`. Add `--replace` to update an existing one:

```bash
queryslope baseline target/queryslope/report.json
```

Check the limits and compare the report with the baseline, if there is one:

```bash
queryslope check target/queryslope/report.json
```

Compare the reports of two branches and show the result:

```bash
queryslope compare --baseline main.json --current feature.json --serve
```

Combine the reports of several modules:

```bash
queryslope report orders/target/queryslope/report.json billing/target/queryslope/report.json --output combined
```

`check` and `compare` write the report including the comparison if `--output` names a directory.
`queryslope help <command>` lists all options.

## Exit codes

| Exit code | Meaning |
| --- | --- |
| 0 | No limit is violated and no query count increased |
| 1 | A limit is violated or a query count increased. `compare` ignores limits |
| 2 | The command is invalid, a file cannot be used or the operation was refused |
| 3 | Some tests could not be compared, and no other test regressed |

Results are written to the standard output and errors to the standard error. With `compare --serve`, the
comparison is printed before the server starts. A server that is stopped with Ctrl+C ends with the exit code
of the signal, usually 130.

`serve` and `baseline` refuse to run on CI servers, see [Baselines](baselines.md#operations).
