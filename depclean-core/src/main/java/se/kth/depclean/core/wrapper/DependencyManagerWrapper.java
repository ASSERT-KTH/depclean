package se.kth.depclean.core.wrapper;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;
import se.kth.depclean.core.Debloater;
import se.kth.depclean.core.analysis.graph.DependencyGraph;
import se.kth.depclean.core.analysis.model.ProjectDependencyAnalysis;

/**
 * Tells a dependency manager (i.e. Maven, Gradle, ...) what to expose so the process can be managed
 * from the core rather than from the dependency manager plugin.
 */
public interface DependencyManagerWrapper {

  /**
   * The dependency manager logger.
   *
   * @return The dependency manager logger
   */
  LogWrapper getLog();

  /**
   * Whether this is a Maven project.
   *
   * @return {@code true} if the is a Maven project
   */
  boolean isMaven();

  /**
   * Whether the project is of 'pom' kind.
   *
   * @return {@code true} if the project is a pom project
   */
  boolean isPackagingPom();

  /**
   * A representation of the dependency manager's dependency graph.
   *
   * @return the graph
   */
  DependencyGraph dependencyGraph();

  /**
   * Where the sources are. Default is src/main/java.
   *
   * @return the graph
   */
  Path getSourceDirectory();

  /** All source roots, including custom source sets. */
  default Set<Path> getSourceDirectories() {
    return Collections.singleton(getSourceDirectory());
  }

  /**
   * Where the tests sources are. Default is src/main/java.
   *
   * @return the graph
   */
  Path getTestDirectory();

  /** All test source roots, including custom test source sets. */
  default Set<Path> getTestDirectories() {
    return Collections.singleton(getTestDirectory());
  }

  /**
   * Where the sources are compiled to.
   *
   * @return the paths to the compiled sources folders
   */
  Set<Path> getOutputDirectories();

  /**
   * Where the tests sources are compiled to.
   *
   * @return the paths to the compiled test sources folders
   */
  Set<Path> getTestOutputDirectories();

  /**
   * Find classes used in processors.
   *
   * @return the processors
   */
  Set<String> collectUsedClassesFromProcessors();

  /**
   * Directories containing the project's main resource files, e.g. {@code src/main/resources} and
   * {@code src/main/webapp}. Classes referenced in XML resources (Spring XML configurations,
   * web.xml, etc.) are considered used. The returned directories may not exist.
   *
   * @return the main resource directories
   */
  Set<Path> getResourcesDirectories();

  /**
   * Directories containing the project's test resource files, e.g. {@code src/test/resources}. The
   * returned directories may not exist.
   *
   * @return the test resource directories
   */
  Set<Path> getTestResourcesDirectories();

  /**
   * The instance that will debloat the config file.
   *
   * @param analysis the depclean analysis
   * @return the debloater
   */
  Debloater getDebloater(ProjectDependencyAnalysis analysis);

  /**
   * The build directory path.
   *
   * @return the build directory path
   */
  Path getBuildDirectory();

  /**
   * Gets the JSON representation of the dependency tree, annotated with the analysis results.
   *
   * @param analysis the depclean analysis result
   * @param classUsageFile the class usage file
   * @param createCallGraphCsv whether to write the call graph of usages down
   * @param includeTypeLists whether to list the classes, and the used classes, of every dependency
   *     instead of only counting them
   * @return the JSON tree
   */
  String getTreeAsJson(
      ProjectDependencyAnalysis analysis,
      File classUsageFile,
      boolean createCallGraphCsv,
      boolean includeTypeLists);
}
