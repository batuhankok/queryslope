package me.batuhan.queryslope.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Runs real builds that resolve the published plugin and modules from local repositories. */
class QuerySlopePluginTest {

  private static final String VERSION = System.getProperty("queryslope.version");

  @TempDir private Path project;

  @ParameterizedTest
  @ValueSource(strings = {"kotlin", "groovy"})
  void shouldDetectARegression(String language) throws IOException {
    writeSettings(language, "");
    writeBuild(project, language);
    writeTest(project, "OrderRepositoryTest");

    assertThat(run("test", "queryslopeCheck").getOutput())
        .contains("There is no baseline, so only the limits were checked.");
    assertThat(run("queryslopeBaseline").getOutput()).contains("Review and commit the file.");
    assertThat(fail("queryslopeBaseline").getOutput()).contains("already exists");
    assertThat(run("check").getOutput()).contains("Baseline comparison: no regressions.");

    BuildResult regression = fail("check", "-Pqueries=2");
    assertThat(regression.getOutput())
        .contains(
            "the number of queries increased from 1 to 2.",
            "A limit is violated or a query count increased.");
    assertThat(project.resolve("build/queryslope/comparison.json")).exists();
    assertThat(fail("queryslopeCompare").getOutput())
        .contains("Baseline comparison: 1 regression.");

    run("queryslopeBaseline", "--replace");
    run("queryslopeCompare", "queryslopeReport");
  }

  @Test
  void shouldCheckLimitsWithoutABaseline() throws IOException {
    writeSettings("kotlin", "");
    writeBuild(project, "kotlin");
    writeTest(project, "OrderRepositoryTest");

    BuildResult tests = fail("test", "-Pqueries=4");
    assertThat(tests.task(":test").getOutcome()).isEqualTo(TaskOutcome.FAILED);

    assertThat(fail("queryslopeCheck").getOutput())
        .contains("Limit violated: com.example.shop.OrderRepositoryTest#shouldStayWithinLimit()");
  }

  @Test
  void shouldExplainInvalidInput() throws IOException {
    writeSettings("kotlin", "");
    writeBuild(project, "kotlin");

    assertThat(fail("queryslopeCheck").getOutput()).contains("report.json does not exist.");
    assertThat(fail("queryslopeServe").getOutput()).contains("Run the tests first.");
    assertThat(fail("queryslopeReport").getOutput()).contains("There is no report to write.");

    Path report = project.resolve("build/queryslope/report.json");
    Files.createDirectories(report.getParent());
    Files.writeString(report, "{");
    assertThat(fail("queryslopeCheck").getOutput()).contains("Failed to load");
  }

  @Test
  void shouldNotServeOrRecordOnCiServers() throws IOException {
    writeSettings("kotlin", "");
    writeBuild(project, "kotlin");
    writeTest(project, "OrderRepositoryTest");
    run("test");
    Map<String, String> environment = new TreeMap<>(System.getenv());
    environment.put("CI", "true");

    assertThat(runner("queryslopeServe").withEnvironment(environment).buildAndFail().getOutput())
        .contains("The server cannot run on a CI server.");
    assertThat(runner("queryslopeBaseline").withEnvironment(environment).buildAndFail().getOutput())
        .contains("CI");
    assertThat(project.resolve(".queryslope")).doesNotExist();
  }

  @Test
  void shouldWriteTheReportAgainAfterCleanWithABuildCache() throws IOException {
    writeSettings("kotlin", "");
    writeBuild(project, "kotlin");
    writeTest(project, "OrderRepositoryTest");
    String cache = "-Dorg.gradle.caching=true";
    run("test", cache);
    assertThat(run("test", cache).task(":test").getOutcome()).isEqualTo(TaskOutcome.UP_TO_DATE);

    run("clean", "test", cache);

    assertThat(project.resolve("build/queryslope/report.html")).exists();
  }

  @Test
  void shouldCombineTheReportsOfSubprojects() throws IOException {
    writeSettings("kotlin", "include(\"orders\", \"billing\")");
    Files.writeString(
        project.resolve("build.gradle.kts"),
        "plugins { id(\"me.batuhan.queryslope\") version \"" + VERSION + "\" apply true }\n");
    for (String name : List.of("orders", "billing")) {
      Path subproject = Files.createDirectory(project.resolve(name));
      writeBuild(subproject, "kotlin");
      writeTest(
          subproject, name.equals("orders") ? "OrderRepositoryTest" : "InvoiceRepositoryTest");
    }

    run("test", "queryslopeReport");

    assertThat(project.resolve("build/queryslope/report.json"))
        .content()
        .contains("OrderRepositoryTest", "InvoiceRepositoryTest");
  }

  @ParameterizedTest
  @ValueSource(strings = "8.14.9")
  void shouldSupportTheOldestDocumentedGradleVersion(String version) throws IOException {
    writeSettings("kotlin", "");
    writeBuild(project, "kotlin");
    writeTest(project, "OrderRepositoryTest");

    runner("check").withGradleVersion(version).build();

    assertThat(project.resolve("build/queryslope/report.html")).exists();
  }

  private BuildResult run(String... arguments) {
    return runner(arguments).build();
  }

  private BuildResult fail(String... arguments) {
    return runner(arguments).buildAndFail();
  }

  private GradleRunner runner(String... arguments) {
    List<String> all = new ArrayList<>(List.of(arguments));
    all.add("--configuration-cache");
    all.add("--warning-mode=fail");
    // The result must not depend on whether these tests run on a CI server.
    Map<String, String> environment = new TreeMap<>(System.getenv());
    List.of("CI", "JENKINS_URL", "TF_BUILD", "TEAMCITY_VERSION").forEach(environment::remove);
    return GradleRunner.create()
        .withProjectDir(project.toFile())
        .withEnvironment(environment)
        .withArguments(all);
  }

  private void writeSettings(String language, String modules) throws IOException {
    String plugins = Path.of(System.getProperty("queryslope.repositories.plugin")).toUri() + "";
    String artifacts = Path.of(System.getProperty("queryslope.repositories.modules")).toUri() + "";
    String file = language.equals("kotlin") ? "settings.gradle.kts" : "settings.gradle";
    Files.writeString(
        project.resolve(file),
        """
        pluginManagement {
            repositories {
                maven { url = uri("%1$s") }
                maven { url = uri("%2$s") }
                gradlePluginPortal()
            }
        }
        dependencyResolutionManagement {
            repositories {
                maven { url = uri("%2$s") }
                mavenCentral()
            }
        }
        rootProject.name = "shop"
        %3$s
        """
            .formatted(plugins, artifacts, modules));
  }

  private static void writeBuild(Path directory, String language) throws IOException {
    boolean kotlin = language.equals("kotlin");
    String template =
        kotlin
            ? """
            plugins {
                java
                id("me.batuhan.queryslope")PLUGIN_VERSION
            }

            dependencies {
                testImplementation(platform("me.batuhan.queryslope:queryslope-bom:VERSION"))
                testImplementation("me.batuhan.queryslope:queryslope-junit5")
                testImplementation("me.batuhan.queryslope:queryslope-jdbc")
                testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
                testImplementation("com.h2database:h2:2.3.232")
                testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
            }

            tasks.test {
                useJUnitPlatform()
                systemProperty("queries", providers.gradleProperty("queries").getOrElse("1"))
            }

            tasks.check {
                dependsOn(tasks.queryslopeCheck)
            }
            """
            : """
            plugins {
                id 'java'
                id 'me.batuhan.queryslope'PLUGIN_VERSION
            }

            dependencies {
                testImplementation platform('me.batuhan.queryslope:queryslope-bom:VERSION')
                testImplementation 'me.batuhan.queryslope:queryslope-junit5'
                testImplementation 'me.batuhan.queryslope:queryslope-jdbc'
                testImplementation 'org.junit.jupiter:junit-jupiter:5.12.2'
                testImplementation 'com.h2database:h2:2.3.232'
                testRuntimeOnly 'org.junit.platform:junit-platform-launcher:1.12.2'
            }

            tasks.named('test') {
                useJUnitPlatform()
                systemProperty 'queries', providers.gradleProperty('queries').getOrElse('1')
            }

            tasks.named('check') {
                dependsOn 'queryslopeCheck'
            }
            """;
    // A subproject uses the plugin version of the root project.
    boolean root = !Files.exists(directory.resolveSibling("settings.gradle.kts"));
    String quote = kotlin ? "\"" : "'";
    Files.writeString(
        directory.resolve(kotlin ? "build.gradle.kts" : "build.gradle"),
        template
            .replace("PLUGIN_VERSION", root ? " version " + quote + VERSION + quote : "")
            .replace("VERSION", VERSION));
  }

  private static void writeTest(Path directory, String name) {
    Path source = directory.resolve("src/test/java/com/example/shop/" + name + ".java");
    try {
      Files.createDirectories(source.getParent());
      Files.writeString(
          source,
          """
          package com.example.shop;

          import java.sql.Connection;
          import java.sql.Statement;
          import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
          import me.batuhan.queryslope.junit5.MaxQueries;
          import org.h2.jdbcx.JdbcDataSource;
          import org.junit.jupiter.api.Test;

          class %s {

            @Test
            @MaxQueries(3)
            void shouldStayWithinLimit() throws Exception {
              JdbcDataSource h2 = new JdbcDataSource();
              h2.setURL("jdbc:h2:mem:shop");
              try (Connection connection = QuerySlopeDataSource.wrap(h2).getConnection();
                  Statement statement = connection.createStatement()) {
                for (int i = 0; i < Integer.getInteger("queries"); i++) {
                  statement.executeQuery("select 1").close();
                }
              }
            }
          }
          """
              .formatted(name));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
