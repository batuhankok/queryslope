package me.batuhan.queryslope.junit5;

import java.net.URISyntaxException;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.Optional;

/** Finds the report directory of the module that contains a test class. */
final class ReportDirectory {

  private static final String NAME = "queryslope";

  private ReportDirectory() {}

  static Optional<Path> forTestClass(Class<?> testClass) {
    return classesDirectory(testClass)
        .flatMap(ReportDirectory::enclosingBuildDirectory)
        .or(() -> buildDirectoryOf(Path.of("").toAbsolutePath()))
        .map(directory -> directory.resolve(NAME));
  }

  private static Optional<Path> classesDirectory(Class<?> testClass) {
    CodeSource source = testClass.getProtectionDomain().getCodeSource();
    if (source == null || source.getLocation() == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(Path.of(source.getLocation().toURI()));
    } catch (URISyntaxException | IllegalArgumentException | FileSystemNotFoundException e) {
      return Optional.empty();
    }
  }

  /** Looks for the output directory of a build, for example above {@code target/test-classes}. */
  static Optional<Path> enclosingBuildDirectory(Path classes) {
    for (Path path = classes; path.getParent() != null; path = path.getParent()) {
      if (buildDirectoryOf(path.getParent()).filter(path::equals).isPresent()) {
        return Optional.of(path);
      }
    }
    return Optional.empty();
  }

  /** IDEs compile to other directories, but run tests in the directory of the module. */
  static Optional<Path> buildDirectoryOf(Path module) {
    if (Files.exists(module.resolve("pom.xml"))) {
      return Optional.of(module.resolve("target"));
    }
    if (Files.exists(module.resolve("build.gradle"))
        || Files.exists(module.resolve("build.gradle.kts"))) {
      return Optional.of(module.resolve("build"));
    }
    return Optional.empty();
  }
}
