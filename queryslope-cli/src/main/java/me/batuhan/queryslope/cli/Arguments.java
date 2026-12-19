package me.batuhan.queryslope.cli;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The files and options that follow the name of a command. */
final class Arguments {

  private final List<String> files = new ArrayList<>();
  private final Map<String, String> values = new HashMap<>();
  private final Set<String> flags = new HashSet<>();

  private Arguments() {}

  /**
   * Parses arguments. A value may follow its option as the next argument or after an equals sign.
   *
   * @param command the command, which defines the options
   */
  static Arguments parse(Command command, List<String> arguments) throws UsageException {
    Arguments result = new Arguments();
    for (int i = 0; i < arguments.size(); i++) {
      String argument = arguments.get(i);
      if (!argument.startsWith("--")) {
        if (argument.startsWith("-") && argument.length() > 1) {
          throw new UsageException("Unknown option " + argument + ".");
        }
        result.files.add(argument);
        continue;
      }
      int equals = argument.indexOf('=');
      String name = equals < 0 ? argument : argument.substring(0, equals);
      if (command.flags().contains(name)) {
        if (equals >= 0) {
          throw new UsageException("The option " + name + " has no value.");
        }
        result.flags.add(name);
      } else if (command.options().contains(name)) {
        String value;
        if (equals >= 0) {
          value = argument.substring(equals + 1);
        } else if (i + 1 < arguments.size() && !arguments.get(i + 1).startsWith("--")) {
          value = arguments.get(++i);
        } else {
          value = "";
        }
        if (value.isEmpty()) {
          throw new UsageException("The option " + name + " requires a value.");
        }
        if (result.values.put(name, value) != null) {
          throw new UsageException("The option " + name + " occurs more than once.");
        }
      } else {
        throw new UsageException("Unknown option " + name + ".");
      }
    }
    return result;
  }

  /** {@return the files, at least one} */
  List<Path> files() throws UsageException {
    if (files.isEmpty()) {
      throw new UsageException("The path of a report is missing.");
    }
    List<Path> paths = new ArrayList<>();
    for (String file : files) {
      paths.add(toPath(file));
    }
    return paths;
  }

  Path singleFile() throws UsageException {
    List<Path> paths = files();
    if (paths.size() > 1) {
      throw new UsageException("Only one report is expected.");
    }
    return paths.get(0);
  }

  void rejectFiles() throws UsageException {
    if (!files.isEmpty()) {
      throw new UsageException("Unexpected argument " + files.get(0) + ".");
    }
  }

  Optional<Path> path(String option) throws UsageException {
    String value = values.get(option);
    return value == null ? Optional.empty() : Optional.of(toPath(value));
  }

  Path requiredPath(String option) throws UsageException {
    Optional<Path> path = path(option);
    if (path.isEmpty()) {
      throw new UsageException("The option " + option + " is missing.");
    }
    return path.get();
  }

  Optional<String> text(String option) {
    return Optional.ofNullable(values.get(option));
  }

  boolean has(String option) {
    return flags.contains(option);
  }

  private static Path toPath(String value) throws UsageException {
    try {
      return Path.of(value);
    } catch (InvalidPathException e) {
      throw new UsageException("The path " + value + " is invalid.");
    }
  }
}
