package se.kth.depclean;

import java.util.HashSet;
import java.util.Set;
import org.gradle.api.Project;
import org.jspecify.annotations.Nullable;

/** This extension class allows you to add optional parameters to the default (debloat) task. */
public class DepCleanGradlePluginExtension {

  /** Creates an extension with all optional reports and failure checks disabled. */
  public DepCleanGradlePluginExtension() {
    // Field initializers define the defaults before the build script runs.
  }

  /** The Gradle project to analyze. */
  @Nullable public Project project = null;

  /** Skip plugin execution completely. */
  public boolean skipDepClean = false;

  /**
   * If this is true, DepClean will not analyze the test sources in the project, and, therefore, the
   * dependencies that are only used for testing will be considered unused. This property is useful
   * to detect dependencies that have a compile scope but are only used during testing. Hence, these
   * dependencies should have a test scope.
   */
  public boolean ignoreTest = false;

  /**
   * If this is true, and DepClean reported any unused direct dependency in the dependency tree,
   * then the project's build fails immediately after running DepClean.
   */
  public boolean failIfUnusedDirect = false;

  /**
   * If this is true, and DepClean reported any unused transitive dependency in the dependency tree,
   * then the project's build fails immediately after running DepClean.
   */
  public boolean failIfUnusedTransitive = false;

  /**
   * If this is true, and DepClean reported any unused inherited dependency in the dependency tree,
   * then the project's build fails immediately after running DepClean.
   */
  public boolean failIfUnusedInherited = false;

  /**
   * If this is true, DepClean writes a debloated {@code dependencies} block without unused
   * dependencies to "debloated-dependencies.gradle", in root of the project.
   */
  public boolean createBuildDebloated = false;

  /**
   * If this is true, DepClean creates a JSON file with the result of the analysis. The file is
   * called "depclean-results.json" and it is located in /build.
   */
  public boolean createResultJson = false;

  /**
   * If this is true, DepClean creates a CSV file with the result of the analysis with the columns:
   * OriginClass,TargetClass,Dependency. The file is called "class-usage.csv" and it is located in
   * /build. It is only written together with the JSON result, i.e. when {@code createResultJson} is
   * also true.
   */
  public boolean createClassUsageCsv;

  /**
   * Skip named configurations such as compileClasspath. The legacy names compile and testCompile
   * skip both compile and runtime classpaths for the corresponding source set.
   */
  @Nullable public Set<String> ignoreConfiguration;

  /**
   * Add a list of dependencies, identified by their coordinates, to be ignored by DepClean during
   * the analysis and considered as used dependencies. Useful to override incomplete result caused
   * by bytecode-level analysis. Each regular expression must match a coordinate as printed in the
   * analysis results, i.e. <code>group:name:version:configuration</code>.
   */
  @Nullable public Set<String> ignoreDependency;

  /** Run dependency analysis in a separate JVM for each project. */
  public boolean forkJvm;

  /** Include allTypes and usedTypes in each JSON dependency. */
  public boolean includeTypeLists;

  /** Write depclean-callgraph.csv alongside the JSON report. */
  public boolean createCallGraphCsv;

  /** Maven-compatible alias for ignoreTest. */
  public boolean ignoreTests;

  /** Regular expressions matching dependency coordinates, combined with ignoreDependency. */
  public Set<String> ignoreDependencies = new HashSet<>();

  /** Exclude dependencies with matching report scopes. */
  public Set<String> ignoreScopes = new HashSet<>();

  /** Fail for unused inherited direct dependencies. */
  public boolean failIfUnusedInheritedDirect;

  /** Fail for unused inherited transitive dependencies. */
  public boolean failIfUnusedInheritedTransitive;

  /** {@return the configured {@link #forkJvm} value} */
  public boolean isForkJvm() {
    return forkJvm;
  }

  /** {@return the configured {@link #includeTypeLists} value} */
  public boolean isIncludeTypeLists() {
    return includeTypeLists;
  }

  /** {@return whether either CSV option is enabled} */
  public boolean isCreateCallGraphCsv() {
    return createCallGraphCsv || createClassUsageCsv;
  }

  /** {@return whether either test filter is enabled} */
  public boolean isIgnoreTests() {
    return ignoreTests || ignoreTest;
  }

  /** {@return combined coordinate patterns from both dependency filters} */
  public Set<String> getIgnoreDependencies() {
    Set<String> patterns = new HashSet<>(ignoreDependencies);
    if (ignoreDependency != null) {
      patterns.addAll(ignoreDependency);
    }
    return patterns;
  }

  /** {@return ignored scopes after mapping test to testCompile} */
  public Set<String> getIgnoreScopes() {
    Set<String> scopes = new HashSet<>(ignoreScopes);
    if (isIgnoreTests() || scopes.contains("test")) {
      scopes.add("testCompile");
    }
    return scopes;
  }

  /** {@return whether unused direct inherited dependencies fail the build} */
  public boolean isFailIfUnusedInheritedDirect() {
    return failIfUnusedInheritedDirect || failIfUnusedInherited;
  }

  /** {@return whether unused transitive inherited dependencies fail the build} */
  public boolean isFailIfUnusedInheritedTransitive() {
    return failIfUnusedInheritedTransitive || failIfUnusedInherited;
  }

  /** {@return the project override, or null to analyze the current project} */
  @Nullable
  public Project getProject() {
    return project;
  }

  /** {@return the configured {@link #skipDepClean} value} */
  public boolean isSkipDepClean() {
    return skipDepClean;
  }

  /** {@return the configured {@link #ignoreTest} value} */
  public boolean isIgnoreTest() {
    return ignoreTest;
  }

  /** {@return the configured {@link #failIfUnusedDirect} value} */
  public boolean isFailIfUnusedDirect() {
    return failIfUnusedDirect;
  }

  /** {@return the configured {@link #failIfUnusedTransitive} value} */
  public boolean isFailIfUnusedTransitive() {
    return failIfUnusedTransitive;
  }

  /** {@return the configured {@link #failIfUnusedInherited} value} */
  public boolean isFailIfUnusedInherited() {
    return failIfUnusedInherited;
  }

  /** {@return the configured {@link #createBuildDebloated} value} */
  public boolean isCreateBuildDebloated() {
    return createBuildDebloated;
  }

  /** {@return the configured {@link #createResultJson} value} */
  public boolean isCreateResultJson() {
    return createResultJson;
  }

  /** {@return the configured {@link #createClassUsageCsv} value} */
  public boolean isCreateClassUsageCsv() {
    return createClassUsageCsv;
  }

  /** {@return the configured {@link #ignoreConfiguration} value} */
  @Nullable
  public Set<String> getIgnoreConfiguration() {
    return ignoreConfiguration;
  }

  /** {@return the configured {@link #ignoreDependency} value} */
  @Nullable
  public Set<String> getIgnoreDependency() {
    return ignoreDependency;
  }
}
