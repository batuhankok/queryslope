package me.batuhan.queryslope.cli;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** The commands with their options and help texts. */
enum Command {
  SERVE(
      Set.of("--baseline", "--port", "--path"),
      Set.of(),
      "Show a report in the browser",
      """
      Usage: queryslope serve <report.json> [options]

      Shows a report at http://localhost:8000/queryslope until you press Ctrl+C.

        --baseline <file>  Compare the report with a baseline or an earlier report
        --port <number>    Port on the local machine (default 8000, 0 for any free port)
        --path <path>      Path of the dashboard (default /queryslope)
      """),
  REPORT(
      Set.of("--output"),
      Set.of(),
      "Write a report in all formats, or combine several reports",
      """
      Usage: queryslope report <report.json>... --output <directory>

      Writes report.html, report.json, summary.md, junit.xml and queries.csv. Several reports, for
      example those of the modules of a project, are combined.

        --output <directory>  Directory for the report
      """),
  BASELINE(
      Set.of("--baseline"),
      Set.of("--replace"),
      "Accept a report as the baseline",
      """
      Usage: queryslope baseline <report.json> [options]

      Writes a baseline. Review and commit the file. This command does not run on CI servers.

        --baseline <file>  File to write (default .queryslope/baseline.json)
        --replace          Replace an existing baseline
      """),
  COMPARE(
      Set.of("--baseline", "--current", "--output", "--port", "--path"),
      Set.of("--serve"),
      "Compare two reports",
      """
      Usage: queryslope compare --baseline <file> --current <report.json> [options]

      Compares a report with a baseline or an earlier report.

        --baseline <file>     Baseline or earlier report
        --current <file>      Current report
        --output <directory>  Write a report that includes the comparison
        --serve               Show the comparison in the browser until you press Ctrl+C
        --port <number>       Port for --serve (default 8000, 0 for any free port)
        --path <path>         Path for --serve (default /queryslope)
      """),
  CHECK(
      Set.of("--baseline", "--output"),
      Set.of(),
      "Fail if a limit is violated or a query count increased",
      """
      Usage: queryslope check <report.json> [options]

      Checks the limits of a report and compares it with the baseline.

        --baseline <file>     Baseline (default .queryslope/baseline.json, if it exists)
        --output <directory>  Write a report that includes the comparison
      """),
  HELP(
      Set.of(),
      Set.of(),
      "Describe the commands",
      """
      Usage: queryslope help [command]
      """);

  static final String EXIT_CODES =
      """
      Exit codes:
        0  No limit is violated and no query count increased
        1  A limit is violated or a query count increased
        2  The command is invalid, a file cannot be used or the operation was refused
        3  Some tests could not be compared
      """;

  private final Set<String> options;
  private final Set<String> flags;
  private final String summary;
  private final String usage;

  Command(Set<String> options, Set<String> flags, String summary, String usage) {
    this.options = options;
    this.flags = flags;
    this.summary = summary;
    this.usage = usage;
  }

  static Optional<Command> find(String name) {
    return Arrays.stream(values()).filter(command -> command.toString().equals(name)).findFirst();
  }

  Set<String> options() {
    return options;
  }

  Set<String> flags() {
    return flags;
  }

  String usage() {
    return usage;
  }

  static String overview() {
    StringBuilder text =
        new StringBuilder("Usage: queryslope <command> [arguments]\n\nCommands:\n");
    for (Command command : values()) {
      text.append(String.format(Locale.ROOT, "  %-9s %s%n", command, command.summary));
    }
    return text.append("\nRun queryslope help <command> for the options of a command.\n\n")
        .append(EXIT_CODES)
        .toString();
  }

  @Override
  public String toString() {
    return name().toLowerCase(Locale.ROOT);
  }
}
