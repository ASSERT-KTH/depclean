package se.kth.depclean;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonWriter;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.logging.Logger;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import se.kth.depclean.analysis.GradleDependencyGraph;
import se.kth.depclean.core.Debloater;
import se.kth.depclean.core.analysis.graph.ClassUsageGraph;
import se.kth.depclean.core.analysis.graph.DependencyGraph;
import se.kth.depclean.core.analysis.model.AggregatorUsage;
import se.kth.depclean.core.analysis.model.DependencyAnalysisInfo;
import se.kth.depclean.core.analysis.model.DependencyUsage;
import se.kth.depclean.core.analysis.model.ProjectDependencyAnalysis;
import se.kth.depclean.core.model.Dependency;
import se.kth.depclean.core.wrapper.DependencyManagerWrapper;
import se.kth.depclean.core.wrapper.LogWrapper;
import se.kth.depclean.utils.DependencyUtils;

/** Gradle-specific inputs and outputs for the dependency-manager-neutral analysis. */
final class GradleDependencyManager implements DependencyManagerWrapper {

  private final Logger logger;
  private final DependencyGraph graph;
  private final Path projectDirectory;
  private final Path buildDirectory;
  private final String projectName;
  private final String projectGroup;
  private final String projectVersion;
  private final Set<Path> sourceDirectories;
  private final Set<Path> testDirectories;
  private final Set<Path> outputDirectories;
  private final Set<Path> testOutputDirectories;
  private final Set<Path> resourcesDirectories;
  private final Set<Path> testResourcesDirectories;
  private final Set<String> processorClasses;

  GradleDependencyManager(Project project, Set<String> ignoredConfigurations) {
    this.logger = project.getLogger();
    this.projectDirectory = project.getProjectDir().toPath();
    this.buildDirectory = project.getLayout().getBuildDirectory().get().getAsFile().toPath();
    this.projectName = project.getName();
    this.projectGroup = project.getGroup().toString();
    this.projectVersion = project.getVersion().toString();
    Set<SourceSet> sourceSets = sourceSets(project);
    this.sourceDirectories = sourceDirectories(sourceSets, false);
    this.testDirectories = sourceDirectories(sourceSets, true);
    this.outputDirectories = outputDirectories(sourceSets, false);
    this.testOutputDirectories = outputDirectories(sourceSets, true);
    this.resourcesDirectories = resourcesDirectories(sourceSets, false);
    this.testResourcesDirectories = resourcesDirectories(sourceSets, true);
    this.processorClasses = processorClasses(project);
    DependencyUtils dependencyUtils = new DependencyUtils();
    Set<Configuration> resolvable = dependencyUtils.getResolvableConfigurations(project);
    Set<Configuration> configurations = new HashSet<>();
    for (Configuration configuration : resolvable) {
      String normalized = normalizeConfiguration(configuration.getName());
      boolean ignored =
          ignoredConfigurations.stream()
              .map(GradleDependencyManager::normalizeConfiguration)
              .anyMatch(normalized::equals);
      if (!ignored) {
        configurations.add(configuration);
      }
    }
    this.graph =
        new GradleDependencyGraph(
            project,
            configurations,
            dependencyUtils.getSelfDeclaredModules(new HashSet<>(project.getConfigurations())));
  }

  GradleDependencyManager(String serialized, Logger logger) {
    this.logger = logger;
    JsonObject snapshot = JsonParser.parseString(serialized).getAsJsonObject();
    projectDirectory = Path.of(snapshot.get("projectDirectory").getAsString());
    buildDirectory = Path.of(snapshot.get("buildDirectory").getAsString());
    projectName = snapshot.get("projectName").getAsString();
    projectGroup = snapshot.get("projectGroup").getAsString();
    projectVersion = snapshot.get("projectVersion").getAsString();
    sourceDirectories = readPaths(snapshot.getAsJsonArray("sourceDirectories"));
    testDirectories = readPaths(snapshot.getAsJsonArray("testDirectories"));
    outputDirectories = readPaths(snapshot.getAsJsonArray("outputDirectories"));
    testOutputDirectories = readPaths(snapshot.getAsJsonArray("testOutputDirectories"));
    resourcesDirectories = readPaths(snapshot.getAsJsonArray("resourcesDirectories"));
    testResourcesDirectories = readPaths(snapshot.getAsJsonArray("testResourcesDirectories"));
    processorClasses = readStrings(snapshot.getAsJsonArray("processorClasses"));
    graph = new GradleDependencyGraph(snapshot);
  }

  String snapshot() {
    JsonObject snapshot = new JsonObject();
    snapshot.addProperty("projectDirectory", projectDirectory.toString());
    snapshot.addProperty("buildDirectory", buildDirectory.toString());
    snapshot.addProperty("projectName", projectName);
    snapshot.addProperty("projectGroup", projectGroup);
    snapshot.addProperty("projectVersion", projectVersion);
    writePaths(snapshot, "sourceDirectories", sourceDirectories);
    writePaths(snapshot, "testDirectories", testDirectories);
    writePaths(snapshot, "outputDirectories", outputDirectories);
    writePaths(snapshot, "testOutputDirectories", testOutputDirectories);
    writePaths(snapshot, "resourcesDirectories", resourcesDirectories);
    writePaths(snapshot, "testResourcesDirectories", testResourcesDirectories);
    JsonArray processors = new JsonArray();
    processorClasses.stream().sorted().forEach(processors::add);
    snapshot.add("processorClasses", processors);
    ((GradleDependencyGraph) graph).writeSnapshot(snapshot);
    return snapshot.toString();
  }

  @Override
  public LogWrapper getLog() {
    return new LogWrapper() {
      @Override
      public void info(String message) {
        logger.lifecycle(message);
      }

      @Override
      public void error(String message) {
        logger.error(message);
      }

      @Override
      public void debug(String message) {
        logger.debug(message);
      }
    };
  }

  @Override
  public boolean isMaven() {
    return false;
  }

  @Override
  public boolean isPackagingPom() {
    return false;
  }

  @Override
  public DependencyGraph dependencyGraph() {
    return graph;
  }

  @Override
  public Path getSourceDirectory() {
    return sourceDirectories.stream().findFirst().orElse(projectDirectory.resolve("src/main/java"));
  }

  @Override
  public Set<Path> getSourceDirectories() {
    return sourceDirectories;
  }

  @Override
  public Path getTestDirectory() {
    return testDirectories.stream().findFirst().orElse(projectDirectory.resolve("src/test/java"));
  }

  @Override
  public Set<Path> getTestDirectories() {
    return testDirectories;
  }

  @Override
  public Set<Path> getOutputDirectories() {
    return outputDirectories;
  }

  @Override
  public Set<Path> getTestOutputDirectories() {
    return testOutputDirectories;
  }

  @Override
  public Set<String> collectUsedClassesFromProcessors() {
    return processorClasses;
  }

  private Set<String> processorClasses(Project project) {
    Configuration processors = project.getConfigurations().findByName("annotationProcessor");
    if (processors == null || !processors.isCanBeResolved()) {
      return Collections.emptySet();
    }
    Set<String> result = new HashSet<>();
    try {
      for (File file : processors.getFiles()) {
        if (!file.isFile() || !file.getName().endsWith(".jar")) {
          continue;
        }
        try (JarFile jar = new JarFile(file)) {
          java.util.jar.JarEntry service =
              jar.getJarEntry("META-INF/services/javax.annotation.processing.Processor");
          if (service == null) {
            continue;
          }
          try (BufferedReader reader =
              new BufferedReader(
                  new java.io.InputStreamReader(
                      jar.getInputStream(service), StandardCharsets.UTF_8))) {
            reader
                .lines()
                .map(line -> line.split("#", 2)[0].trim())
                .filter(line -> !line.isEmpty())
                .forEach(result::add);
          }
        }
      }
    } catch (IOException e) {
      logger.warn("Could not read annotation processor declarations: {}", e.getMessage());
    }
    return result;
  }

  @Override
  public Set<Path> getResourcesDirectories() {
    return resourcesDirectories;
  }

  @Override
  public Set<Path> getTestResourcesDirectories() {
    return testResourcesDirectories;
  }

  @Override
  public Debloater getDebloater(ProjectDependencyAnalysis analysis) {
    return () -> {
      File output = projectDirectory.resolve("debloated-dependencies.gradle").toFile();
      StringBuilder text = new StringBuilder("dependencies {\n");
      Set<Dependency> dependenciesToWrite = new HashSet<>(analysis.getUsedDirectDependencies());
      dependenciesToWrite.addAll(analysis.getUsedTransitiveDependencies());
      for (Dependency dependency :
          dependenciesToWrite.stream()
              .sorted(java.util.Comparator.comparing(Dependency::toString))
              .toList()) {
        String configuration =
            dependency.getScope() != null
                    && dependency.getScope().toLowerCase(java.util.Locale.ROOT).contains("test")
                ? "testImplementation"
                : "implementation";
        text.append("    ")
            .append(configuration)
            .append(" '")
            .append(dependency.getGroupId())
            .append(':')
            .append(dependency.getDependencyId())
            .append(':')
            .append(dependency.getVersion())
            .append("'\n");
      }
      text.append("}\n");
      java.nio.file.Files.writeString(output.toPath(), text);
      logger.lifecycle("debloated-dependencies.gradle file created in: " + output);
    };
  }

  @Override
  public Path getBuildDirectory() {
    return buildDirectory;
  }

  @Override
  public String getTreeAsJson(
      ProjectDependencyAnalysis analysis,
      File classUsageFile,
      boolean createCallGraphCsv,
      boolean includeTypeLists) {
    try {
      StringWriter out = new StringWriter();
      JsonWriter json = new JsonWriter(out);
      json.setIndent("  ");
      json.setSerializeNulls(false);
      writeProject(json, analysis, includeTypeLists);
      json.flush();
      if (createCallGraphCsv) {
        writeCallGraph(classUsageFile.toPath(), analysis);
      }
      return out.toString();
    } catch (IOException e) {
      throw new IllegalStateException("Unable to create dependency report", e);
    }
  }

  private void writeCallGraph(Path file, ProjectDependencyAnalysis analysis) throws IOException {
    java.util.Map<String, Dependency> dependencyByClass = new java.util.HashMap<>();
    for (java.util.Map.Entry<Dependency, se.kth.depclean.core.analysis.DependencyTypes> entry :
        analysis.getDependencyClassesMap().entrySet().stream()
            .sorted(
                java.util.Map.Entry.comparingByKey(
                    java.util.Comparator.comparing(Dependency::toString)))
            .toList()) {
      entry
          .getValue()
          .getAllTypes()
          .forEach(type -> dependencyByClass.putIfAbsent(type.getValue(), entry.getKey()));
    }
    ClassUsageGraph usageGraph = analysis.getClassUsageGraph();
    try (java.io.BufferedWriter writer =
        Files.newBufferedWriter(
            file, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
      usageGraph.getUsagesPerClass().entrySet().stream()
          .sorted(java.util.Map.Entry.comparingByKey())
          .forEach(usages ->
              usages.getValue().stream()
                  .sorted()
                  .forEach(target -> {
                    Dependency dependency = dependencyByClass.get(target);
                    if (dependency != null) {
                      try {
                        writer.write(
                            usages.getKey()
                                + ","
                                + target
                                + ","
                                + dependency.getGroupId()
                                + ":"
                                + dependency.getDependencyId()
                                + ":"
                                + dependency.getVersion()
                                + "\n");
                      } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                      }
                    }
                  }));
    } catch (java.io.UncheckedIOException e) {
      throw e.getCause();
    }
  }

  private void writeProject(
      JsonWriter json, ProjectDependencyAnalysis analysis, boolean includeTypeLists)
      throws IOException {
    Dependency root = graph.projectCoordinates();
    json.beginObject()
        .name("id")
        .value(coordinate(root) + ":null")
        .name("coordinates")
        .value(coordinate(root))
        .name("groupId")
        .value(root.getGroupId())
        .name("artifactId")
        .value(root.getDependencyId())
        .name("version")
        .value(root.getVersion())
        .name("packaging")
        .value("jar")
        .name("size")
        .value(root.getSize())
        .name("type")
        .value("unknown")
        .name("status")
        .value("unknown")
        .name("parent")
        .value("unknown")
        .name("typeCount")
        .value(0)
        .name("usedTypeCount")
        .value(0)
        .name("usageRatio")
        .value(0.0)
        .name("usedOnlyByTests")
        .value(false)
        .name("children")
        .beginArray();
    Set<Dependency> topLevel = new HashSet<>(graph.directDependencies());
    topLevel.addAll(graph.inheritedDirectDependencies());
    for (Dependency dependency :
        topLevel.stream().sorted(java.util.Comparator.comparing(Dependency::toString)).toList()) {
      writeDependency(json, analysis, dependency, root, includeTypeLists, new HashSet<>());
    }
    json.endArray().endObject();
  }

  private void writeDependency(
      JsonWriter json,
      ProjectDependencyAnalysis analysis,
      Dependency dependency,
      Dependency parent,
      boolean includeTypeLists,
      Set<Dependency> visited)
      throws IOException {
    String coordinates = coordinate(dependency);
    DependencyAnalysisInfo info = analysis.getDependencyInfo(coordinates);
    if (info == null || !visited.add(dependency)) {
      return;
    }
    String id =
        dependency.getGroupId()
            + ":"
            + dependency.getDependencyId()
            + ":jar:"
            + dependency.getVersion()
            + ":"
            + dependency.getScope();
    json.beginObject()
        .name("id")
        .value(id)
        .name("coordinates")
        .value(coordinates)
        .name("groupId")
        .value(dependency.getGroupId())
        .name("artifactId")
        .value(dependency.getDependencyId())
        .name("version")
        .value(dependency.getVersion())
        .name("scope")
        .value(dependency.getScope())
        .name("packaging")
        .value("jar")
        .name("size")
        .value(info.size())
        .name("type")
        .value(info.type())
        .name("status")
        .value(info.status())
        .name("parent")
        .value(coordinate(parent));
    json.name("typeCount").value(info.allTypes().size());
    json.name("usedTypeCount").value(info.usedTypes().size());
    json.name("usageRatio")
        .value(
            info.allTypes().isEmpty()
                ? 0.0
                : (double) info.usedTypes().size() / info.allTypes().size());
    if (includeTypeLists) {
      writeStrings(json, "allTypes", info.allTypes());
      writeStrings(json, "usedTypes", info.usedTypes());
    }
    json.name("usedOnlyByTests").value(info.usedOnlyByTests());
    DependencyUsage usage = info.usage();
    if (usage != null) {
      json.name("usage").beginObject();
      writeStrings(json, "mainClasses", usage.getMainClasses());
      writeStrings(json, "testClasses", usage.getTestClasses());
      writeStrings(json, "dependencies", usage.getDependencies());
      writeStrings(json, "services", usage.getServices());
      writeStrings(json, "xmlResources", usage.getXmlResourceClasses());
      writeStrings(json, "imports", usage.getImportedClasses());
      writeStrings(json, "annotationProcessors", usage.getAnnotationProcessors());
      json.name("ignored").value(usage.isIgnored()).endObject();
    }
    AggregatorUsage aggregator = info.aggregator();
    if (aggregator != null) {
      json.name("aggregator")
          .beginObject()
          .name("dependencies")
          .value(aggregator.getDependencies())
          .name("usedDependencies")
          .value(aggregator.getUsedDependencies())
          .endObject();
    }
    json.name("children").beginArray();
    for (Dependency child :
        graph.getDependenciesForParent(dependency).stream()
            .sorted(java.util.Comparator.comparing(Dependency::toString))
            .toList()) {
      writeDependency(json, analysis, child, dependency, includeTypeLists, visited);
    }
    json.endArray().endObject();
  }

  private static void writeStrings(JsonWriter json, String name, Iterable<String> values)
      throws IOException {
    json.name(name).beginArray();
    for (String value : values) {
      json.value(value);
    }
    json.endArray();
  }

  private static String coordinate(Dependency dependency) {
    return dependency.getGroupId()
        + ":"
        + dependency.getDependencyId()
        + ":"
        + dependency.getVersion();
  }

  private static Set<SourceSet> sourceSets(Project project) {
    SourceSetContainer sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
    if (sourceSets == null) {
      return Collections.emptySet();
    }
    Set<SourceSet> result = new HashSet<>();
    sourceSets.forEach(result::add);
    return result;
  }

  private static boolean isTestSourceSet(SourceSet sourceSet) {
    return sourceSet.getName().toLowerCase(java.util.Locale.ROOT).contains("test");
  }

  private static Set<Path> sourceDirectories(Set<SourceSet> sourceSets, boolean tests) {
    return sourceSets.stream()
        .filter(sourceSet -> isTestSourceSet(sourceSet) == tests)
        .flatMap(sourceSet -> sourceSet.getAllJava().getSrcDirs().stream())
        .map(File::toPath)
        .collect(Collectors.toSet());
  }

  private static Set<Path> outputDirectories(Set<SourceSet> sourceSets, boolean tests) {
    return sourceSets.stream()
        .filter(sourceSet -> isTestSourceSet(sourceSet) == tests)
        .flatMap(sourceSet -> sourceSet.getOutput().getClassesDirs().getFiles().stream())
        .map(File::toPath)
        .collect(Collectors.toSet());
  }

  private static Set<Path> resourcesDirectories(Set<SourceSet> sourceSets, boolean tests) {
    return sourceSets.stream()
        .filter(sourceSet -> isTestSourceSet(sourceSet) == tests)
        .flatMap(sourceSet -> sourceSet.getResources().getSrcDirs().stream())
        .map(File::toPath)
        .collect(Collectors.toSet());
  }

  private static void writePaths(JsonObject snapshot, String name, Set<Path> paths) {
    JsonArray values = new JsonArray();
    paths.stream().map(Path::toString).sorted().forEach(values::add);
    snapshot.add(name, values);
  }

  private static Set<Path> readPaths(JsonArray values) {
    Set<Path> result = new HashSet<>();
    values.forEach(value -> result.add(Path.of(value.getAsString())));
    return result;
  }

  private static Set<String> readStrings(JsonArray values) {
    Set<String> result = new HashSet<>();
    values.forEach(value -> result.add(value.getAsString()));
    return result;
  }

  private static String normalizeConfiguration(String configuration) {
    if (configuration.equals("runtimeClasspath") || configuration.equals("compileClasspath")) {
      return "compile";
    }
    if (configuration.equals("testCompileClasspath")
        || configuration.equals("testRuntimeClasspath")) {
      return "testCompile";
    }
    return configuration;
  }
}
