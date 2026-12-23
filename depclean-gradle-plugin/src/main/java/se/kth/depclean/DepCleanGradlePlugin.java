package se.kth.depclean;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.tasks.SourceSetContainer;
import org.jspecify.annotations.NonNull;

/** Registers a cacheable task backed by serializable snapshots of Gradle project models. */
public class DepCleanGradlePlugin implements Plugin<Project> {

  @Override
  public void apply(@NonNull Project project) {
    project.getExtensions().create("depclean", DepCleanGradlePluginExtension.class);
    createTask(project);
  }

  /** Registers the task that analyzes this project. */
  public void createTask(Project project) {
    project
        .getTasks()
        .register(
            "debloat",
            DepCleanGradleTask.class,
            task -> {
              task.setGroup("dependency management");
              task.setDescription(
                  "Analyze project dependencies and report the dependencies that can be removed.");
              task.getAnalysisMarker()
                  .set(project.getLayout().getBuildDirectory().file("depclean-analysis.marker"));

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
                snapshots.add(DepCleanGradleAction.snapshot(analyzedProject));
                task.getAnalysisInputs().from(analyzedProject.fileTree("src"));
                task.getAnalysisInputs()
                    .from(
                        analyzedProject
                            .getConfigurations()
                            .matching(Configuration::isCanBeResolved));
                SourceSetContainer sourceSets =
                    analyzedProject.getExtensions().findByType(SourceSetContainer.class);
                if (sourceSets != null) {
                  sourceSets.forEach(sourceSet ->
                      task.getAnalysisInputs().from(sourceSet.getOutput().getClassesDirs()));
                }
                addOutputs(task, analyzedProject, extension);
              }
              task.getAnalysisData().set(snapshots);
            });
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
