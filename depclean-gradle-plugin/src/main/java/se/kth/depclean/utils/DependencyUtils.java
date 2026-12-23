package se.kth.depclean.utils;

import java.util.HashSet;
import java.util.Set;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ConfigurationContainer;
import org.jspecify.annotations.NonNull;

/** Selects resolvable classpaths and identifies declarations in a Gradle project. */
public final class DependencyUtils {

  /** Creates a stateless configuration selector. */
  public DependencyUtils() {}

  /**
   * Get project's resolvable configurations only. This is the Gradle 8+ compatible way to get
   * configurations for dependency analysis. We filter out configurations that are marked as
   * non-resolvable to avoid the "Resolving dependency configuration 'xyz' is not allowed as it is
   * defined as 'canBeResolved=false'" error.
   *
   * @param project Project
   * @return Project's resolvable configurations.
   */
  public Set<Configuration> getResolvableConfigurations(Project project) {
    ConfigurationContainer configurationContainer = project.getConfigurations();

    // Use a very conservative approach - only include configurations we know work
    Set<Configuration> resolvableConfigurations =
        collectResolvableConfigurations(
            project,
            configurationContainer,
            new String[] {
              "compileClasspath", "runtimeClasspath", "testCompileClasspath", "testRuntimeClasspath"
            },
            "safe");

    // If no safe configurations found, try legacy configurations
    if (resolvableConfigurations.isEmpty()) {
      resolvableConfigurations =
          collectResolvableConfigurations(
              project,
              configurationContainer,
              new String[] {"compile", "runtime", "testCompile", "testRuntime"},
              "legacy");
    }

    project.getLogger().info("Found {} resolvable configurations", resolvableConfigurations.size());
    return resolvableConfigurations;
  }

  private Set<Configuration> collectResolvableConfigurations(
      Project project, ConfigurationContainer container, String[] configNames, String label) {
    Set<Configuration> result = new HashSet<>();
    for (String configName : configNames) {
      Configuration config = container.findByName(configName);
      if (config != null && config.isCanBeResolved()) {
        try {
          // Double-check by trying to access basic metadata
          config.getState();
          result.add(config);
          project.getLogger().debug("Including {} configuration: {}", label, configName);
        } catch (Exception e) {
          project
              .getLogger()
              .debug(
                  "Skipping problematic {} configuration {}: {}",
                  label,
                  configName,
                  e.getMessage());
        }
      }
    }
    return result;
  }

  /**
   * Returns the modules that the build declares itself, as {@code group:name} pairs.
   *
   * <p>Gradle's resolution model does not record who added a dependency, so this is the closest
   * available signal: anything that ends up as a first-level dependency without appearing here was
   * contributed by an applied plugin or a convention, and is therefore treated as inherited. A
   * plugin that declares its dependencies inside a {@code dependencies { }} block is
   * indistinguishable from a hand-written declaration and counts as declared.
   *
   * <p>Only declarable configurations are inspected: a resolvable classpath such as {@code
   * compileClasspath} is a bucket that never carries declarations itself.
   *
   * @param configurations All the configurations of the project.
   * @return A set of {@code group:name} identifiers.
   */
  @NonNull
  public Set<String> getSelfDeclaredModules(final Set<Configuration> configurations) {
    Set<String> selfDeclaredModules = new HashSet<>();
    for (Configuration configuration : configurations) {
      if (!configuration.isCanBeDeclared()) {
        continue;
      }
      for (org.gradle.api.artifacts.Dependency dependency : configuration.getDependencies()) {
        if (dependency.getGroup() != null && dependency.getName() != null) {
          selfDeclaredModules.add(dependency.getGroup() + ":" + dependency.getName());
        }
      }
    }
    return selfDeclaredModules;
  }
}
