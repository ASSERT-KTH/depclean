package se.kth.depclean;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.tasks.SourceSetContainer;
import org.jspecify.annotations.NonNull;
import se.kth.depclean.utils.DependencyUtils;

/** Registers a cacheable task backed by serializable snapshots of Gradle project models. */
public class DepCleanGradlePlugin implements Plugin<Project> {

  /** Creates the plugin that registers the depclean extension and debloat task. */
  public DepCleanGradlePlugin() {}

  @Override
  public void apply(@NonNull Project project) {
    project.getExtensions().create("depclean", DepCleanGradlePluginExtension.class);
    createTask(project);
    registerTask(project, true);
  }

  /**
   * Registers the analysis task.
   *
   * @param project the project that owns the task
   */
  public void createTask(Project project) {
    registerTask(project, false);
  }

  private static void registerTask(Project project, boolean report) {
    project
        .getTasks()
        .register(
            report ? "depcleanReport" : "debloat",
            DepCleanGradleTask.class,
            task -> {
              task.setGroup("dependency management");
              task.setDescription(
                  report
                      ? "Write a read-only dependency analysis report."
                      : "Analyze project dependencies and report the dependencies that can be removed.");
              task.getAnalysisMarker()
                  .set(
                      project
                          .getLayout()
                          .getBuildDirectory()
                          .file(report ? "depclean-report.marker" : "depclean-analysis.marker"));

              List<Project> analyzedProjects = new ArrayList<>();
              if (project.equals(project.getRootProject())) {
                analyzedProjects.addAll(project.getAllprojects());
              } else {
                analyzedProjects.add(project);
              }
              List<String> snapshots = new ArrayList<>();
              for (Project analyzedProject : analyzedProjects) {
                DepCleanGradlePluginExtension extension =
                    analyzedProject.getExtensions().findByType(DepCleanGradlePluginExtension.class);
                if (extension == null) {
                  continue;
                }
                Project target =
                    extension.getProject() == null ? analyzedProject : extension.getProject();
                Set<Configuration> configurations =
                    extension.isSkipDepClean()
                        ? Set.of()
                        : analysisConfigurations(target, extension);
                snapshots.add(
                    DepCleanGradleAction.snapshot(target, extension, configurations, report));
                if (extension.isSkipDepClean()) {
                  continue;
                }
                task.getAnalysisInputs().from(configurations);
                SourceSetContainer sourceSets =
                    target.getExtensions().findByType(SourceSetContainer.class);
                if (sourceSets != null) {
                  sourceSets.forEach(sourceSet -> {
                    task.getAnalysisInputs().from(sourceSet.getAllJava().getSrcDirs());
                    task.getAnalysisInputs().from(sourceSet.getResources().getSrcDirs());
                    task.getAnalysisInputs().from(sourceSet.getOutput().getClassesDirs());
                  });
                }
                if (report) {
                  task.getAnalysisOutputs()
                      .from(target.getLayout().getBuildDirectory().file(GradleHtmlReport.FILE));
                } else {
                  addOutputs(task, target, extension);
                }
              }
              task.getAnalysisData().set(snapshots);
            });
  }

  static Set<Configuration> analysisConfigurations(
      Project project, DepCleanGradlePluginExtension extension) {
    Set<Configuration> configurations = new DependencyUtils().getResolvableConfigurations(project);
    Set<String> ignored = extension.getIgnoreConfiguration();
    if (ignored != null) {
      configurations.removeIf(configuration -> {
        String name = configuration.getName();
        return ignored.contains(name)
            || switch (name) {
              case "compileClasspath", "runtimeClasspath" -> ignored.contains("compile");
              case "testCompileClasspath", "testRuntimeClasspath" ->
                  ignored.contains("testCompile");
              default -> false;
            };
      });
    }
    return configurations;
  }

  private static void addOutputs(
      DepCleanGradleTask task, Project project, DepCleanGradlePluginExtension extension) {
    if (extension.isCreateResultJson()) {
      task.getAnalysisOutputs()
          .from(project.getLayout().getBuildDirectory().file("depclean-results.json"));
      if (extension.isCreateCallGraphCsv()) {
        task.getAnalysisOutputs()
            .from(project.getLayout().getBuildDirectory().file("depclean-callgraph.csv"));
      }
      if (extension.isCreateClassUsageCsv()) {
        task.getAnalysisOutputs()
            .from(project.getLayout().getBuildDirectory().file("class-usage.csv"));
      }
    }
    if (extension.isCreateBuildDebloated()) {
      File output =
          project
              .getLayout()
              .getProjectDirectory()
              .file("debloated-dependencies.gradle")
              .getAsFile();
      task.getAnalysisOutputs().from(output);
    }
  }
}
