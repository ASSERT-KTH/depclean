package se.kth.depclean.analysis;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.gradle.api.artifacts.ResolvedDependency;
import se.kth.depclean.core.analysis.graph.DependencyGraph;
import se.kth.depclean.core.model.Dependency;

/** Gradle's resolved configurations represented as the dependency graph used by depclean-core. */
public final class GradleDependencyGraph implements DependencyGraph {

  private final Dependency project;
  private final Set<Dependency> all = new HashSet<>();
  private final Set<Dependency> direct = new HashSet<>();
  private final Set<Dependency> inheritedDirect = new HashSet<>();
  private final Set<Dependency> transitive = new HashSet<>();
  private final Set<Dependency> inheritedTransitive = new HashSet<>();
  private final Map<Dependency, Set<Dependency>> children = new HashMap<>();

  /**
   * Recreates the dependency graph from the serializable task snapshot.
   *
   * @param snapshot the serialized dependency nodes and edges
   */
  public GradleDependencyGraph(JsonObject snapshot) {
    JsonObject projectJson = snapshot.getAsJsonObject("projectDependency");
    this.project = dependency(projectJson);
    Map<String, Dependency> byId = new HashMap<>();
    JsonArray dependencies = snapshot.getAsJsonArray("dependencies");
    for (int i = 0; i < dependencies.size(); i++) {
      JsonObject item = dependencies.get(i).getAsJsonObject();
      Dependency dependency = dependency(item);
      String id = dependency.toString();
      byId.put(id, dependency);
      all.add(dependency);
      String category = item.get("category").getAsString();
      switch (category) {
        case "direct" -> direct.add(dependency);
        case "inheritedDirect" -> inheritedDirect.add(dependency);
        case "transitive" -> transitive.add(dependency);
        case "inheritedTransitive" -> inheritedTransitive.add(dependency);
        default ->
            throw new IllegalArgumentException("Unknown Gradle dependency category " + category);
      }
    }
    JsonArray edges = snapshot.getAsJsonArray("edges");
    for (int i = 0; i < edges.size(); i++) {
      JsonObject edge = edges.get(i).getAsJsonObject();
      Dependency parent = byId.get(edge.get("parent").getAsString());
      Dependency child = byId.get(edge.get("child").getAsString());
      if (parent != null && child != null) {
        children.computeIfAbsent(parent, ignored -> new HashSet<>()).add(child);
      }
    }
    transitive.removeAll(direct);
    transitive.removeAll(inheritedDirect);
    inheritedTransitive.removeAll(direct);
    inheritedTransitive.removeAll(inheritedDirect);
    inheritedTransitive.removeAll(transitive);
  }

  /**
   * Collects dependencies from the selected classpaths.
   *
   * @param project the project under analysis
   * @param configurations resolvable classpaths after applying filters
   * @param selfDeclaredModules group and module names declared in this project
   */
  public GradleDependencyGraph(
      org.gradle.api.Project project,
      Set<Configuration> configurations,
      Set<String> selfDeclaredModules) {
    this.project =
        new Dependency(
            project.getGroup().toString(),
            project.getName(),
            project.getVersion().toString(),
            project.getLayout().getBuildDirectory().dir("classes").get().getAsFile());

    java.util.List<Configuration> orderedConfigurations = new ArrayList<>(configurations);
    orderedConfigurations.sort(
        java.util.Comparator.comparing(configuration ->
            configuration.getName().toLowerCase(java.util.Locale.ROOT).contains("test")));
    for (Configuration configuration : orderedConfigurations) {
      try {
        Set<ResolvedDependency> roots =
            configuration
                .getResolvedConfiguration()
                .getLenientConfiguration()
                .getFirstLevelModuleDependencies();
        for (ResolvedDependency root : roots) {
          boolean declared =
              selfDeclaredModules.contains(root.getModuleGroup() + ":" + root.getModuleName());
          Set<Dependency> rootDependencies =
              addArtifacts(
                  root,
                  normalizeScope(configuration.getName()),
                  declared ? direct : inheritedDirect);
          for (Dependency rootDependency : rootDependencies) {
            addChildren(
                root,
                rootDependency,
                normalizeScope(configuration.getName()),
                declared ? transitive : inheritedTransitive,
                new HashSet<>());
          }
        }
      } catch (RuntimeException ignored) {
        // Gradle configurations can contain unresolved optional variants; other configurations
        // still provide the dependency graph.
      }
    }
    all.addAll(direct);
    all.addAll(inheritedDirect);
    all.addAll(transitive);
    all.addAll(inheritedTransitive);
  }

  private void addChildren(
      ResolvedDependency parentNode,
      Dependency parentDependency,
      String scope,
      Set<Dependency> category,
      Set<ResolvedDependency> visited) {
    if (!visited.add(parentNode)) {
      return;
    }
    for (ResolvedDependency childNode : parentNode.getChildren()) {
      Set<Dependency> childDependencies = addArtifacts(childNode, scope, category);
      children
          .computeIfAbsent(parentDependency, ignored -> new HashSet<>())
          .addAll(childDependencies);
      for (Dependency childDependency : childDependencies) {
        addChildren(childNode, childDependency, scope, category, visited);
      }
    }
  }

  private static String normalizeScope(String configuration) {
    if (configuration.equals("compileClasspath") || configuration.equals("runtimeClasspath")) {
      return "compile";
    }
    if (configuration.equals("testCompileClasspath")
        || configuration.equals("testRuntimeClasspath")) {
      return "testCompile";
    }
    return configuration;
  }

  /**
   * Adds a dependency graph snapshot to a task input.
   *
   * @param snapshot the task input to populate
   */
  public void writeSnapshot(JsonObject snapshot) {
    JsonObject projectJson = new JsonObject();
    writeDependency(projectJson, project);
    snapshot.add("projectDependency", projectJson);
    JsonArray dependencies = new JsonArray();
    addDependencies(dependencies, direct, "direct");
    addDependencies(dependencies, inheritedDirect, "inheritedDirect");
    addDependencies(dependencies, transitive, "transitive");
    addDependencies(dependencies, inheritedTransitive, "inheritedTransitive");
    snapshot.add("dependencies", dependencies);
    JsonArray edges = new JsonArray();
    children.entrySet().stream()
        .sorted(
            java.util.Map.Entry.comparingByKey(
                java.util.Comparator.comparing(Dependency::toString)))
        .forEach(entry ->
            entry.getValue().stream()
                .sorted(java.util.Comparator.comparing(Dependency::toString))
                .forEach(child -> {
                  JsonObject edge = new JsonObject();
                  edge.addProperty("parent", entry.getKey().toString());
                  edge.addProperty("child", child.toString());
                  edges.add(edge);
                }));
    snapshot.add("edges", edges);
  }

  private void addDependencies(JsonArray result, Set<Dependency> dependencies, String category) {
    for (Dependency dependency : dependencies) {
      JsonObject item = new JsonObject();
      writeDependency(item, dependency);
      item.addProperty("category", category);
      result.add(item);
    }
  }

  private static void writeDependency(JsonObject json, Dependency dependency) {
    json.addProperty("group", dependency.getGroupId());
    json.addProperty("name", dependency.getDependencyId());
    json.addProperty("version", dependency.getVersion());
    json.addProperty("scope", dependency.getScope());
    json.addProperty(
        "file", dependency.getFile() == null ? null : dependency.getFile().getAbsolutePath());
  }

  private static Dependency dependency(JsonObject json) {
    String file =
        json.has("file") && !json.get("file").isJsonNull() ? json.get("file").getAsString() : null;
    return new Dependency(
        json.get("group").getAsString(),
        json.get("name").getAsString(),
        json.get("version").getAsString(),
        json.has("scope") && !json.get("scope").isJsonNull()
            ? json.get("scope").getAsString()
            : null,
        file == null ? null : new java.io.File(file));
  }

  private Set<Dependency> addArtifacts(
      ResolvedDependency node, String scope, Set<Dependency> category) {
    Set<Dependency> result = new HashSet<>();
    for (ResolvedArtifact artifact : node.getModuleArtifacts()) {
      Dependency dependency =
          new Dependency(
              artifact.getModuleVersion().getId().getGroup(),
              artifact.getName(),
              artifact.getModuleVersion().getId().getVersion(),
              scope,
              artifact.getFile());
      if (scope.equals("testCompile")) {
        Dependency compileDependency =
            all.stream()
                .filter(existing -> "compile".equals(existing.getScope()))
                .filter(existing -> existing.getGroupId().equals(dependency.getGroupId()))
                .filter(existing -> existing.getDependencyId().equals(dependency.getDependencyId()))
                .filter(existing -> existing.getVersion().equals(dependency.getVersion()))
                .findFirst()
                .orElse(null);
        if (compileDependency != null) {
          category.add(compileDependency);
          result.add(compileDependency);
          continue;
        }
      }
      category.add(dependency);
      all.add(dependency);
      result.add(dependency);
    }
    return result;
  }

  @Override
  public Dependency projectCoordinates() {
    return project;
  }

  @Override
  public Set<Dependency> directDependencies() {
    return Collections.unmodifiableSet(direct);
  }

  @Override
  public Set<Dependency> transitiveDependencies() {
    Set<Dependency> result = new HashSet<>(transitive);
    result.removeAll(direct);
    result.removeAll(inheritedDirect);
    result.removeAll(inheritedTransitive);
    return Collections.unmodifiableSet(result);
  }

  @Override
  public Set<Dependency> inheritedDirectDependencies() {
    return Collections.unmodifiableSet(inheritedDirect);
  }

  @Override
  public Set<Dependency> inheritedTransitiveDependencies() {
    Set<Dependency> result = new HashSet<>(inheritedTransitive);
    result.removeAll(direct);
    result.removeAll(inheritedDirect);
    result.removeAll(transitive);
    return Collections.unmodifiableSet(result);
  }

  @Override
  public Set<Dependency> allDependencies() {
    return Collections.unmodifiableSet(all);
  }

  @Override
  public Set<Dependency> getDependenciesForParent(Dependency parent) {
    return Collections.unmodifiableSet(children.getOrDefault(parent, Collections.emptySet()));
  }
}
