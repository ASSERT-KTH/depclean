package se.kth.depclean;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Set;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.gradle.api.logging.Logger;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import se.kth.depclean.core.DepCleanManager;
import se.kth.depclean.core.analysis.AnalysisFailureException;

/** Captures Gradle model data as task inputs and runs the shared depclean-core manager. */
public final class DepCleanGradleAction {

  /** Retained for the public Gradle writing helpers. */
  private static java.util.Map<ResolvedArtifact, String> ArtifactConfigurationMap =
      new java.util.HashMap<>();

  private DepCleanGradleAction() {}

  /**
   * Captures a project before task execution so the task action needs no live Project reference.
   */
  static String snapshot(Project project) {
    DepCleanGradlePluginExtension extension =
        project.getExtensions().getByType(DepCleanGradlePluginExtension.class);
    if (extension.getProject() != null) {
      project = extension.getProject();
    }
    JsonObject snapshot =
        JsonParser.parseString(
                new GradleDependencyManager(
                        project,
                        extension.getIgnoreConfiguration() == null
                            ? Collections.emptySet()
                            : extension.getIgnoreConfiguration())
                    .snapshot())
            .getAsJsonObject();
    snapshot.addProperty("skipDepClean", extension.isSkipDepClean());
    snapshot.addProperty("ignoreTest", extension.isIgnoreTests());
    snapshot.addProperty("failIfUnusedDirect", extension.isFailIfUnusedDirect());
    snapshot.addProperty("failIfUnusedTransitive", extension.isFailIfUnusedTransitive());
    snapshot.addProperty("failIfUnusedInheritedDirect", extension.isFailIfUnusedInheritedDirect());
    snapshot.addProperty(
        "failIfUnusedInheritedTransitive", extension.isFailIfUnusedInheritedTransitive());
    snapshot.addProperty("forkJvm", extension.isForkJvm());
    snapshot.addProperty("includeTypeLists", extension.isIncludeTypeLists());
    snapshot.addProperty("createCallGraphCsv", extension.isCreateCallGraphCsv());
    snapshot.addProperty("createBuildDebloated", extension.isCreateBuildDebloated());
    snapshot.addProperty("createResultJson", extension.isCreateResultJson());
    snapshot.addProperty("createClassUsageCsv", extension.isCreateClassUsageCsv());
    addStrings(snapshot, "ignoreDependency", extension.getIgnoreDependencies());
    addStrings(snapshot, "ignoreScopes", extension.getIgnoreScopes());
    return snapshot.toString();
  }

  static void execute(String serialized, Logger logger) {
    JsonObject snapshot = JsonParser.parseString(serialized).getAsJsonObject();
    if (snapshot.get("skipDepClean").getAsBoolean()) {
      logger.lifecycle("Skipping DepClean plugin execution");
      return;
    }
    boolean ignoreTest = snapshot.get("ignoreTest").getAsBoolean();
    boolean failDirect = snapshot.get("failIfUnusedDirect").getAsBoolean();
    boolean failTransitive = snapshot.get("failIfUnusedTransitive").getAsBoolean();
    boolean createDebloated = snapshot.get("createBuildDebloated").getAsBoolean();
    boolean createJson = snapshot.get("createResultJson").getAsBoolean();
    boolean createCsv = snapshot.get("createClassUsageCsv").getAsBoolean();
    try {
      new DepCleanManager(
              new GradleDependencyManager(serialized, logger),
              false,
              ignoreTest,
              stringSet(snapshot, "ignoreScopes"),
              stringSet(snapshot, "ignoreDependency"),
              failDirect,
              failTransitive,
              snapshot.get("failIfUnusedInheritedDirect").getAsBoolean(),
              snapshot.get("failIfUnusedInheritedTransitive").getAsBoolean(),
              createDebloated,
              createJson,
              snapshot.get("createCallGraphCsv").getAsBoolean(),
              snapshot.get("includeTypeLists").getAsBoolean(),
              snapshot.get("forkJvm").getAsBoolean())
          .execute();
      if (createJson && createCsv) {
        java.nio.file.Path buildDirectory =
            java.nio.file.Path.of(snapshot.get("buildDirectory").getAsString());
        java.nio.file.Path callGraph = buildDirectory.resolve("depclean-callgraph.csv");
        java.nio.file.Path legacyCallGraph = buildDirectory.resolve("class-usage.csv");
        if (Files.exists(callGraph)) {
          try (var reader = Files.newBufferedReader(callGraph);
              var writer = Files.newBufferedWriter(legacyCallGraph)) {
            reader.readLine();
            writer.write("OriginClass,TargetClass,Dependency\n");
            reader.transferTo(writer);
          }
        }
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

  /** Returns a Gradle artifact as {@code group:name:version:configuration}. */
  @NonNull
  public static String getName(@NonNull ResolvedArtifact artifact) {
    String configuration = normalizeConfigurationName(ArtifactConfigurationMap.get(artifact));
    return artifact.getModuleVersion() + ":" + configuration;
  }

  private static String normalizeConfigurationName(@Nullable String configuration) {
    if (configuration == null) {
      return "compile";
    }
    return switch (configuration) {
      case "runtimeElements", "runtimeClasspath", "apiElements", "compileClasspath" -> "compile";
      case "testRuntimeElements",
          "testRuntimeClasspath",
          "testApiElements",
          "testCompileClasspath" ->
          "testCompile";
      default -> configuration;
    };
  }

  /** Drops the configuration suffix from {@code group:name:version:configuration}. */
  @NonNull
  public static String getArtifactGroupArtifactId(@NonNull String artifact) {
    java.util.List<String> parts = com.google.common.base.Splitter.on(':').splitToList(artifact);
    return parts.get(0) + ":" + parts.get(1) + ":" + parts.get(2);
  }
}
