package se.kth.depclean;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.Set;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.logging.Logger;
import se.kth.depclean.core.AnalysisOptions;
import se.kth.depclean.core.DepCleanManager;
import se.kth.depclean.core.analysis.AnalysisFailureException;

/** Captures Gradle model data as task inputs and runs the shared depclean-core manager. */
public final class DepCleanGradleAction {
  private static final String SKIP = "skipDepClean";

  private DepCleanGradleAction() {}

  /**
   * Captures a project before task execution so the task action needs no live Project reference.
   */
  static String snapshot(
      Project project,
      DepCleanGradlePluginExtension extension,
      Set<Configuration> configurations,
      boolean report) {
    JsonObject snapshot;
    if (extension.isSkipDepClean()) {
      snapshot = new JsonObject();
      snapshot.addProperty("projectName", project.getName());
      snapshot.addProperty(SKIP, true);
      return snapshot.toString();
    }
    snapshot = new GradleDependencyManager(project, configurations).snapshot();
    snapshot.addProperty(SKIP, extension.isSkipDepClean());
    snapshot.addProperty("report", report);
    snapshot.addProperty("ignoreTest", extension.isIgnoreTests());
    snapshot.addProperty("failIfUnusedDirect", !report && extension.isFailIfUnusedDirect());
    snapshot.addProperty("failIfUnusedTransitive", !report && extension.isFailIfUnusedTransitive());
    snapshot.addProperty(
        "failIfUnusedInheritedDirect", !report && extension.isFailIfUnusedInheritedDirect());
    snapshot.addProperty(
        "failIfUnusedInheritedTransitive",
        !report && extension.isFailIfUnusedInheritedTransitive());
    snapshot.addProperty("forkJvm", extension.isForkJvm());
    snapshot.addProperty("includeTypeLists", extension.isIncludeTypeLists());
    snapshot.addProperty("createCallGraphCsv", !report && extension.isCreateCallGraphCsv());
    snapshot.addProperty("createBuildDebloated", !report && extension.isCreateBuildDebloated());
    snapshot.addProperty("createResultJson", !report && extension.isCreateResultJson());
    snapshot.addProperty("createClassUsageCsv", !report && extension.isCreateClassUsageCsv());
    addStrings(snapshot, "ignoreDependency", extension.getIgnoreDependencies());
    addStrings(snapshot, "ignoreScopes", extension.getIgnoreScopes());
    return snapshot.toString();
  }

  static void execute(String serialized, Logger logger) {
    JsonObject snapshot = JsonParser.parseString(serialized).getAsJsonObject();
    if (snapshot.get(SKIP).getAsBoolean()) {
      logger.lifecycle("Skipping DepClean plugin execution");
      return;
    }
    boolean ignoreTest = snapshot.get("ignoreTest").getAsBoolean();
    boolean failDirect = snapshot.get("failIfUnusedDirect").getAsBoolean();
    boolean failTransitive = snapshot.get("failIfUnusedTransitive").getAsBoolean();
    boolean createDebloated = snapshot.get("createBuildDebloated").getAsBoolean();
    boolean createJson = snapshot.get("createResultJson").getAsBoolean();
    try {
      var manager = new GradleDependencyManager(snapshot, logger);
      var analysis =
          new DepCleanManager(
                  manager,
                  AnalysisOptions.builder()
                      .ignoreTests(ignoreTest)
                      .ignoreScopes(stringSet(snapshot, "ignoreScopes"))
                      .ignoreDependencies(stringSet(snapshot, "ignoreDependency"))
                      .failIfUnusedDirect(failDirect)
                      .failIfUnusedTransitive(failTransitive)
                      .failIfUnusedInheritedDirect(
                          snapshot.get("failIfUnusedInheritedDirect").getAsBoolean())
                      .failIfUnusedInheritedTransitive(
                          snapshot.get("failIfUnusedInheritedTransitive").getAsBoolean())
                      .createPomDebloated(createDebloated)
                      .createResultJson(createJson)
                      .createCallGraphCsv(snapshot.get("createCallGraphCsv").getAsBoolean())
                      .includeTypeLists(snapshot.get("includeTypeLists").getAsBoolean())
                      .forkJvm(snapshot.get("forkJvm").getAsBoolean())
                      .build())
              .execute();
      if (analysis != null && snapshot.get("report").getAsBoolean()) {
        GradleHtmlReport.write(
            manager.getBuildDirectory(), snapshot.get("projectName").getAsString(), analysis);
      }
    } catch (AnalysisFailureException | IOException e) {
      throw new GradleException(
          e.getMessage() == null ? "Dependency analysis failed" : e.getMessage(), e);
    }
  }

  private static void addStrings(JsonObject snapshot, String name, Set<String> values) {
    com.google.gson.JsonArray array = new com.google.gson.JsonArray();
    if (values != null) {
      values.stream().sorted().forEach(array::add);
    }
    snapshot.add(name, array);
  }

  private static Set<String> stringSet(JsonObject snapshot, String name) {
    Set<String> result = new java.util.HashSet<>();
    snapshot.getAsJsonArray(name).forEach(value -> result.add(value.getAsString()));
    return result;
  }
}
