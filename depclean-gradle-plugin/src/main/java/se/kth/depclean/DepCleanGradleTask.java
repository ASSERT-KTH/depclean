package se.kth.depclean;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.OutputFiles;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/** Task that analyzes dependencies and writes the requested reports. */
@CacheableTask
public abstract class DepCleanGradleTask extends DefaultTask {

  /** Creates the task whose input properties Gradle supplies. */
  @SuppressWarnings(
      "java:S5993") // Gradle needs a public no-argument constructor for task creation.
  public DepCleanGradleTask() {
    // Gradle provides the managed properties when it creates the task.
  }

  /** {@return serializable Gradle model snapshots, one per project analyzed by this task} */
  @Input
  public abstract ListProperty<String> getAnalysisData();

  /**
   * {@return source files, compiled project classes, and files in resolved dependency
   * configurations}
   */
  @InputFiles
  @PathSensitive(PathSensitivity.RELATIVE)
  public abstract ConfigurableFileCollection getAnalysisInputs();

  /** {@return reports produced according to the extension options} */
  @OutputFiles
  public abstract ConfigurableFileCollection getAnalysisOutputs();

  /** {@return marker output for analysis runs where the user did not request a report file} */
  @OutputFile
  public abstract RegularFileProperty getAnalysisMarker();

  /** Analyzes each project and records successful completion. */
  @TaskAction
  public void analyzeProject() {
    java.util.List<String> snapshots = getAnalysisData().get();
    for (int index = 0; index < snapshots.size(); index++) {
      String snapshot = snapshots.get(index);
      if (index > 0) {
        String projectName =
            com.google.gson.JsonParser.parseString(snapshot)
                .getAsJsonObject()
                .get("projectName")
                .getAsString();
        getLogger().lifecycle("Analyzing subproject: " + projectName);
      }
      DepCleanGradleAction.execute(snapshot, getLogger());
    }
    try {
      java.nio.file.Files.writeString(
          getAnalysisMarker().get().getAsFile().toPath(), "DepClean analysis completed\n");
    } catch (java.io.IOException e) {
      throw new org.gradle.api.GradleException("Could not write DepClean task marker", e);
    }
  }
}
