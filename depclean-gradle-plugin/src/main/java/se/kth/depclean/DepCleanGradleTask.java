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

  /** Serializable Gradle model snapshots, one per project analyzed by this task. */
  @Input
  public abstract ListProperty<String> getAnalysisData();

  /** Source files, compiled project classes, and files in resolved dependency configurations. */
  @InputFiles
  @PathSensitive(PathSensitivity.RELATIVE)
  public abstract ConfigurableFileCollection getAnalysisInputs();

  /** Reports produced according to the extension options. */
  @OutputFiles
  public abstract ConfigurableFileCollection getAnalysisOutputs();

  /** Marker output for analysis runs where the user did not request a report file. */
  @OutputFile
  public abstract RegularFileProperty getAnalysisMarker();

  /** Action that analyzes the project dependencies and show the results. */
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
