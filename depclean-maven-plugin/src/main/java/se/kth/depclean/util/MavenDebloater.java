package se.kth.depclean.util;

import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.Exclusion;
import org.apache.maven.model.Model;
import org.apache.maven.model.io.xpp3.MavenXpp3Writer;
import org.apache.maven.project.MavenProject;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import se.kth.depclean.core.AbstractDebloater;
import se.kth.depclean.core.analysis.model.DebloatedDependency;
import se.kth.depclean.core.analysis.model.ProjectDependencyAnalysis;

/** Writes a debloated pom is needed. */
public class MavenDebloater extends AbstractDebloater<Dependency> {

  private static final Logger log = LoggerFactory.getLogger(MavenDebloater.class);

  private final MavenProject project;
  private final Model model;
  private final List<Dependency> initialDependencies;

  /**
   * Creates the debloater.
   *
   * @param analysis the depclean analysis result
   * @param project the maven project
   * @param model the maven model
   */
  public MavenDebloater(ProjectDependencyAnalysis analysis, MavenProject project, Model model) {
    super(analysis);
    this.project = project;
    this.model = model;
    // Snapshot: on Maven 4 the model hands out a live view that follows setDependencies().
    this.initialDependencies = new ArrayList<>(model.getDependencies());
  }

  @Override
  protected void logDependencies() {
    model
        .getDependencies()
        .forEach(dep -> {
          log.info(
              "Adding {}:{}:{}:{}",
              dep.getGroupId(),
              dep.getArtifactId(),
              logVersion(dep.getVersion()),
              logVersion(dep.getScope()));
          dep.getExclusions()
              .forEach(excl ->
                  log.info(
                      "Excluding {}:{} from {}:{}:{}",
                      excl.getGroupId(),
                      excl.getArtifactId(),
                      dep.getGroupId(),
                      dep.getArtifactId(),
                      logVersion(dep.getVersion())));
        });
  }

  /** The version or scope to log: one the dependency management resolves is not written down. */
  private static String logVersion(String value) {
    return value == null ? "managed" : value;
  }

  @Override
  protected Dependency toProviderDependency(DebloatedDependency debloatedDependency) {
    final Dependency dependency = createDependency(debloatedDependency);
    debloatedDependency.getExclusions().forEach(depToExclude -> exclude(dependency, depToExclude));
    return dependency;
  }

  @Override
  protected void setDependencies(List<Dependency> dependencies) {
    model.setDependencies(dependencies);
  }

  private void exclude(
      Dependency dependency, se.kth.depclean.core.model.Dependency dependencyToExclude) {
    Exclusion exclusion = new Exclusion();
    exclusion.setGroupId(dependencyToExclude.getGroupId());
    exclusion.setArtifactId(dependencyToExclude.getDependencyId());
    dependency.addExclusion(exclusion);
  }

  @Override
  protected void postProcessDependencies() {
    model
        .getDependencies()
        .forEach(dep -> {
          for (Dependency initialDependency : initialDependencies) {
            if (hasVersionAsProperty(initialDependency) && matches(dep, initialDependency)) {
              dep.setVersion(initialDependency.getVersion());
            }
          }
        });
  }

  @Override
  protected void writeFile() throws IOException {
    String pathToDebloatedPom =
        project.getBasedir().getAbsolutePath() + File.separator + "pom-debloated.xml";
    Path path = Paths.get(pathToDebloatedPom);
    writePom(path);
    log.info("POM debloated successfully");
    log.info("pom-debloated.xml file created in: {}", pathToDebloatedPom);
  }

  private boolean hasVersionAsProperty(Dependency initialDependency) {
    if (initialDependency.getVersion() != null) {
      return initialDependency.getVersion().startsWith("$");
    } else {
      return false;
    }
  }

  /**
   * Write pom file to the filesystem.
   *
   * @param pomFile The path to the pom.
   * @throws IOException In case of any IO issue.
   */
  private void writePom(final Path pomFile) throws IOException {
    MavenXpp3Writer writer = new MavenXpp3Writer();
    try (Writer out = Files.newBufferedWriter(pomFile, StandardCharsets.UTF_8)) {
      writer.write(out, model);
    }
  }

  private Artifact findArtifact(se.kth.depclean.core.model.Dependency dependency) {
    return project.getArtifacts().stream()
        .filter(artifact -> matches(artifact, dependency))
        .findFirst()
        .orElseThrow(
            () -> new RuntimeException("Unable to find " + dependency + " in dependencies"));
  }

  private boolean matches(Artifact artifact, se.kth.depclean.core.model.Dependency coordinate) {
    return coordinate.getGroupId().equals(artifact.getGroupId())
        && coordinate.getDependencyId().equals(artifact.getArtifactId())
        && coordinate.getVersion().equals(artifact.getVersion())
        && coordinate.getArtifactType().equals(artifact.getType())
        && coordinate
            .getClassifier()
            .equals(artifact.hasClassifier() ? artifact.getClassifier() : "")
        && Objects.equals(coordinate.getScope(), artifact.getScope())
        && Objects.equals(coordinate.getFile(), artifact.getFile());
  }

  private boolean matches(Dependency dep, Dependency initialDependency) {
    return initialDependency.getManagementKey().equals(dep.getManagementKey());
  }

  /**
   * This method creates a Maven {@link Dependency} object from a depclean {@link
   * se.kth.depclean.core.model.Dependency}.
   *
   * @param dependency The depclean dependency to create the maven dependency.
   * @return The Dependency object.
   */
  private Dependency createDependency(final se.kth.depclean.core.model.Dependency dependency) {
    return createDependency(findArtifact(dependency));
  }

  /**
   * This method creates a {@link Dependency} object from a Maven {@link
   * org.apache.maven.artifact.Artifact}.
   *
   * @param artifact The artifact to create the dependency.
   * @return The Dependency object.
   */
  private Dependency createDependency(final Artifact artifact) {
    Dependency dependency = new Dependency();
    dependency.setGroupId(artifact.getGroupId());
    dependency.setArtifactId(artifact.getArtifactId());
    final Dependency managed = managedAt(artifact);
    if (managed == null) {
      dependency.setVersion(artifact.getVersion());
      dependency.setScope(artifact.getScope());
    } else {
      // The dependency management (a parent or an imported BOM) resolves this version, and the
      // scope when it declares one: leaving them out keeps the debloated pom in step with the
      // management when it is upgraded, instead of pinning the versions it resolved to today.
      if (managed.getScope() == null || !managed.getScope().equals(artifact.getScope())) {
        dependency.setScope(artifact.getScope());
      }
    }
    if (artifact.hasClassifier()) {
      dependency.setClassifier(artifact.getClassifier());
    }
    dependency.setOptional(artifact.isOptional());
    dependency.setType(artifact.getType());
    return dependency;
  }

  /**
   * The dependency management entry of the project that manages this artifact at its resolved
   * version, or null when the management does not manage it at that version (a version resolved by
   * mediation is kept explicit).
   *
   * @param artifact the resolved artifact
   * @return the managed dependency, or null
   */
  @Nullable
  private Dependency managedAt(Artifact artifact) {
    final DependencyManagement management = project.getDependencyManagement();
    if (management == null) {
      return null;
    }
    for (Dependency managed : management.getDependencies()) {
      if (managed.getGroupId().equals(artifact.getGroupId())
          && managed.getArtifactId().equals(artifact.getArtifactId())
          && Objects.equals(managed.getType(), artifact.getType())
          && Objects.equals(managed.getClassifier(), artifact.getClassifier())
          && Objects.equals(managed.getVersion(), artifact.getVersion())) {
        return managed;
      }
    }
    return null;
  }
}
