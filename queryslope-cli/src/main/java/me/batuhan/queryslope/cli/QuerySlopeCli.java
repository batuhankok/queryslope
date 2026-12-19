package me.batuhan.queryslope.cli;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import me.batuhan.queryslope.reporter.ReportOperations;
import me.batuhan.queryslope.reporter.ReportOperations.OperationResult;
import me.batuhan.queryslope.reporter.Verdict;
import me.batuhan.queryslope.server.DashboardContent.ReportFiles;
import me.batuhan.queryslope.server.DashboardServer;
import me.batuhan.queryslope.server.ReportServer;

/**
 * The entry point of the executable JAR. Results are written to the standard output, errors to the
 * standard error. The exit codes are those of {@link Verdict}.
 *
 * @since 1.0.0
 */
public final class QuerySlopeCli {

  private final ReportOperations operations;
  private final PrintStream out;
  private final PrintStream err;

  QuerySlopeCli(ReportOperations operations, PrintStream out, PrintStream err) {
    this.operations = operations;
    this.out = out;
    this.err = err;
  }

  /** Runs a command and exits the JVM. */
  public static void main(String[] arguments) {
    QuerySlopeCli cli = new QuerySlopeCli(new ReportOperations(), System.out, System.err);
    System.exit(cli.run(Arrays.asList(arguments)));
  }

  int run(List<String> arguments) {
    if (arguments.isEmpty()) {
      err.print(Command.overview());
      return Verdict.ERROR.exitCode();
    }
    String name = arguments.get(0);
    List<String> rest = arguments.subList(1, arguments.size());
    if (name.equals("--version")) {
      out.println("QuerySlope " + version());
      return Verdict.PASS.exitCode();
    }
    Optional<Command> command =
        name.equals("--help") ? Optional.of(Command.HELP) : Command.find(name);
    if (command.isEmpty()) {
      err.println("Unknown command " + name + ". Run queryslope help for a list.");
      return Verdict.ERROR.exitCode();
    }
    if (command.get() == Command.HELP) {
      return help(rest);
    }
    if (rest.contains("--help")) {
      return help(List.of(name));
    }
    try {
      return print(execute(command.get(), Arguments.parse(command.get(), rest)));
    } catch (UsageException e) {
      err.println(e.getMessage() + " Run queryslope help " + name + " for the syntax.");
      return Verdict.ERROR.exitCode();
    }
  }

  private int help(List<String> arguments) {
    if (arguments.isEmpty()) {
      out.print(Command.overview());
      return Verdict.PASS.exitCode();
    }
    Optional<Command> command = Command.find(arguments.get(0));
    if (command.isEmpty()) {
      err.println("Unknown command " + arguments.get(0) + ". Run queryslope help for a list.");
      return Verdict.ERROR.exitCode();
    }
    out.print(command.get().usage());
    return Verdict.PASS.exitCode();
  }

  private OperationResult execute(Command command, Arguments arguments) throws UsageException {
    return switch (command) {
      case SERVE -> serve(arguments.singleFile(), arguments.path("--baseline"), arguments);
      case REPORT -> operations.report(arguments.files(), arguments.requiredPath("--output"));
      case BASELINE ->
          operations.record(
              arguments.singleFile(),
              arguments.path("--baseline").orElse(ReportOperations.DEFAULT_BASELINE),
              arguments.has("--replace"));
      case COMPARE -> compare(arguments);
      case CHECK ->
          operations.check(
              arguments.singleFile(),
              arguments.path("--baseline").or(QuerySlopeCli::existingBaseline),
              arguments.path("--output"));
      case HELP -> throw new IllegalStateException("The help has no result");
    };
  }

  private OperationResult compare(Arguments arguments) throws UsageException {
    arguments.rejectFiles();
    Path baseline = arguments.requiredPath("--baseline");
    Path current = arguments.requiredPath("--current");
    OperationResult result = operations.compare(baseline, current, arguments.path("--output"));
    if (!arguments.has("--serve") || result.verdict() == Verdict.ERROR) {
      return result;
    }
    print(result);
    return serve(current, Optional.of(baseline), arguments);
  }

  private OperationResult serve(Path report, Optional<Path> baseline, Arguments arguments)
      throws UsageException {
    int port = DashboardServer.DEFAULT_PORT;
    if (arguments.text("--port").isPresent()) {
      try {
        port = Integer.parseInt(arguments.text("--port").get());
      } catch (NumberFormatException e) {
        throw new UsageException("The port must be a number.");
      }
    }
    String path = arguments.text("--path").orElse(DashboardServer.DEFAULT_PATH);
    return new ReportServer(operations)
        .serve(new ReportFiles(report, baseline), port, path, out::println);
  }

  private static Optional<Path> existingBaseline() {
    return Optional.of(ReportOperations.DEFAULT_BASELINE).filter(Files::exists);
  }

  private int print(OperationResult result) {
    PrintStream stream = result.verdict() == Verdict.ERROR ? err : out;
    stream.println(result.message().stripTrailing());
    return result.verdict().exitCode();
  }

  private static String version() {
    String version = QuerySlopeCli.class.getPackage().getImplementationVersion();
    return version == null ? "(unknown version)" : version;
  }
}
