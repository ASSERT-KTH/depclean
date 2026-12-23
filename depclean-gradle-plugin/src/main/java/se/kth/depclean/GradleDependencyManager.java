package se.kth.depclean;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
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
import se.kth.depclean.core.analysis.model.DebloatedDependency;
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
  private final boolean createClassUsageCsv;
  private final GradleDependencyGraph graph;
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
  private final java.util.Map<String, Set<String>> declarations = new java.util.TreeMap<>();

  GradleDependencyManager(Project project, Set<Configuration> configurations) {
    this.logger = project.getLogger();
    this.createClassUsageCsv = false;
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
    for (Configuration classpath : configurations) {
      for (Configuration source : classpath.getHierarchy()) {
        if (!source.isCanBeDeclared()) continue;
        for (var dependency : source.getDependencies()) {
          if (dependency.getGroup() != null) {
            declarations
                .computeIfAbsent(
                    dependency.getGroup() + ":" + dependency.getName(),
                    ignored -> new java.util.TreeSet<>())
                .add(source.getName());
          }
        }
      }
    }
    DependencyUtils dependencyUtils = new DependencyUtils();
    this.graph =
        new GradleDependencyGraph(
            project,
            configurations,
            dependencyUtils.getSelfDeclaredModules(new HashSet<>(project.getConfigurations())));
  }

  GradleDependencyManager(JsonObject snapshot, Logger logger) {
    this.logger = logger;
    createClassUsageCsv = snapshot.get("createClassUsageCsv").getAsBoolean();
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
    snapshot
        .getAsJsonObject("declarations")
        .entrySet()
        .forEach(entry ->
            declarations.put(
                entry.getKey(),
                new java.util.TreeSet<>(readStrings(entry.getValue().getAsJsonArray()))));
    graph = new GradleDependencyGraph(snapshot);
  }

  JsonObject snapshot() {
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
    JsonObject declared = new JsonObject();
    declarations.forEach((module, names) -> {
      JsonArray values = new JsonArray();
      names.forEach(values::add);
      declared.add(module, values);
    });
    snapshot.add("declarations", declared);
    graph.writeSnapshot(snapshot);
    return snapshot;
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
      Files.writeString(
          output.toPath(), dependenciesBlock(analysis.getUsedDependencies(), declarations));
      logger.lifecycle("debloated-dependencies.gradle file created in: " + output);
    };
  }

  static String dependenciesBlock(
      Set<DebloatedDependency> dependencies, java.util.Map<String, Set<String>> declarations) {
    StringBuilder text = new StringBuilder("dependencies {\n");
    for (DebloatedDependency dependency :
        dependencies.stream()
            .sorted(java.util.Comparator.comparing(Dependency::toString))
            .toList()) {
      String fallback =
          dependency.getScope() != null
                  && dependency.getScope().toLowerCase(java.util.Locale.ROOT).contains("test")
              ? "testImplementation"
              : "implementation";
      String module = dependency.getGroupId() + ":" + dependency.getDependencyId();
      for (String configuration : declarations.getOrDefault(module, Set.of(fallback))) {
        text.append("    ")
            .append(
                configuration.matches("[a-zA-Z][a-zA-Z0-9_]*")
                    ? configuration
                    : "'" + quote(configuration) + "'")
            .append("('")
            .append(quote(coordinate(dependency)))
            .append("')");
        if (!dependency.getExclusions().isEmpty()) {
          text.append(" {\n");
          for (Dependency excluded :
              dependency.getExclusions().stream()
                  .sorted(java.util.Comparator.comparing(Dependency::toString))
                  .toList()) {
            text.append("        exclude group: '")
                .append(quote(excluded.getGroupId()))
                .append("', module: '")
                .append(quote(excluded.getDependencyId()))
                .append("'\n");
          }
          text.append("    }");
        }
        text.append('\n');
      }
    }
    text.append("}\n");
    return text.toString();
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
    try (var writer =
            Files.newBufferedWriter(
                file,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
        var legacy =
            createClassUsageCsv
                ? Files.newBufferedWriter(buildDirectory.resolve("class-usage.csv"))
                : java.io.Writer.nullWriter()) {
      if (createClassUsageCsv) {
        legacy.write("OriginClass,TargetClass,Dependency\n");
      }
      for (var usages : new java.util.TreeMap<>(usageGraph.getUsagesPerClass()).entrySet()) {
        for (String target : new java.util.TreeSet<>(usages.getValue())) {
          Dependency dependency = dependencyByClass.get(target);
          if (dependency != null) {
            String edge = usages.getKey() + "," + target + ",";
            writer.write(edge + canonical(dependency) + "\n");
            if (createClassUsageCsv) {
              legacy.write(edge + coordinate(dependency) + "\n");
            }
          }
        }
      }
    }
  }

  private void writeProject(
      JsonWriter json, ProjectDependencyAnalysis analysis, boolean includeTypeLists)
      throws IOException {
    Dependency root = graph.projectCoordinates();
    json.beginObject()
        .name("id")
        .value(canonical(root) + ":null")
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
        .value(0.0);
    if (includeTypeLists) {
      json.name("allTypes").beginArray().endArray();
      json.name("usedTypes").beginArray().endArray();
    }
    json.name("usedOnlyByTests").value(false).name("children").beginArray();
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
    json.beginObject()
        .name("id")
        .value(canonical(dependency))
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
        .value(canonical(parent));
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

  /** Maven-style JAR identifier, including the scope for dependency nodes. */
  private static String canonical(Dependency dependency) {
    String scope = dependency.getScope();
    return dependency.getGroupId()
        + ":"
        + dependency.getDependencyId()
        + ":jar:"
        + dependency.getVersion()
        + (scope == null || scope.isEmpty() ? "" : ":" + scope);
  }

  private static String quote(String value) {
    return value
        .replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\n", "\\n")
        .replace("\r", "\\r");
  }

  static String coordinate(Dependency dependency) {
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
}
