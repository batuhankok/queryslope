package me.batuhan.queryslope.gradle;

import me.batuhan.queryslope.server.DashboardServer;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskContainer;
import org.gradle.api.tasks.testing.Test;

/**
 * Adds the tasks {@code queryslopeServe}, {@code queryslopeReport}, {@code queryslopeBaseline},
 * {@code queryslopeCompare} and {@code queryslopeCheck}. No task runs the tests, and none is part
 * of another lifecycle task by default.
 *
 * @since 1.0.0
 */
public final class QuerySlopePlugin implements Plugin<Project> {

  private static final String GROUP = "QuerySlope";

  @Override
  public void apply(Project project) {
    Provider<Directory> output = project.getLayout().getBuildDirectory().dir("queryslope");
    QuerySlopeExtension extension =
        project.getExtensions().create("queryslope", QuerySlopeExtension.class);
    extension.getReportFile().convention(output.map(directory -> directory.file("report.json")));
    extension
        .getBaselineFile()
        .convention(project.getLayout().getProjectDirectory().file(".queryslope/baseline.json"));
    extension.getOutputDirectory().convention(output);
    extension.getPort().convention(DashboardServer.DEFAULT_PORT);
    extension.getDashboardPath().convention(DashboardServer.DEFAULT_PATH);

    registerTasks(project, extension);

    project
        .getTasks()
        .withType(Test.class)
        .configureEach(test ->
            // A cached test task would restore its results but not the report.
            test.getOutputs()
                .doNotCacheIf("QuerySlope writes a report during the tests", task -> true));
  }

  private static void registerTasks(Project project, QuerySlopeExtension extension) {
    TaskContainer tasks = project.getTasks();
    tasks
        .withType(QuerySlopeTask.class)
        .configureEach(task -> {
          task.setGroup(GROUP);
          task.getReportFile().convention(extension.getReportFile());
          task.getBaselineFile().convention(extension.getBaselineFile());
          task.mustRunAfter(tasks.withType(Test.class));
        });
    tasks
        .withType(QuerySlopeServerTask.class)
        .configureEach(task -> {
          task.getPort().convention(extension.getPort());
          task.getDashboardPath().convention(extension.getDashboardPath());
        });
    tasks.register(
        "queryslopeServe",
        QuerySlopeServe.class,
        task -> task.setDescription("Shows the report in the browser until you press Ctrl+C."));
    tasks.register(
        "queryslopeReport",
        QuerySlopeReport.class,
        task -> {
          task.setDescription("Combines the reports of this project and its subprojects.");
          task.getOutputDirectory().convention(extension.getOutputDirectory());
          for (Project member : project.getAllprojects()) {
            task.getReportFiles()
                .from(
                    member.equals(project)
                        ? extension.getReportFile()
                        : member.getLayout().getBuildDirectory().file("queryslope/report.json"));
            task.mustRunAfter(member.getTasks().withType(Test.class));
          }
        });
    tasks.register(
        "queryslopeBaseline",
        QuerySlopeBaseline.class,
        task -> {
          task.setDescription("Accepts the report as the baseline.");
          task.getReplace().convention(false);
        });
    tasks.register(
        "queryslopeCompare",
        QuerySlopeCompare.class,
        task -> {
          task.setDescription("Compares the report with the baseline.");
          task.getServe().convention(false);
        });
    tasks.register(
        "queryslopeCheck",
        QuerySlopeCheck.class,
        task ->
            task.setDescription("Checks the limits and compares the report with the baseline."));
  }
}
