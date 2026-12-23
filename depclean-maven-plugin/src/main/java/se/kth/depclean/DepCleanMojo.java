/*
 * Copyright (c) 2020, CASTOR Software Research Centre (www.castor.kth.se)
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT
 * NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL
 * THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT,
 * INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION)
 * HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT,
 * STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED
 * OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package se.kth.depclean;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.Set;
import javax.inject.Inject;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.dependency.graph.DependencyGraphBuilder;
import se.kth.depclean.core.AnalysisOptions;
import se.kth.depclean.core.DepCleanManager;
import se.kth.depclean.core.analysis.AnalysisFailureException;
import se.kth.depclean.core.analysis.model.ProjectDependencyAnalysis;
import se.kth.depclean.report.AnalysisInputs;
import se.kth.depclean.report.AnalysisSnapshot;
import se.kth.depclean.report.AnalysisSnapshotFile;
import se.kth.depclean.wrapper.MavenDependencyManager;

/**
 * This Maven mojo is the main class of DepClean. DepClean is built on top of the
 * maven-dependency-analyzer component. It produces a clean copy of the project's pom file, without
 * bloated dependencies.
 *
 * <p>For reference, see <a
 * href="https://stackoverflow.com/questions/1492000/how-to-get-access-to-mavens-dependency-hierarchy-within-a-plugin">Stack
 * Overflow: Access to Maven's dependency hierarchy within a plugin</a> and <a
 * href="https://maven.apache.org/guides/introduction/introduction-to-optional-and-excludes-dependencies.html">Maven
 * Guide: Optional and Excludes Dependencies</a>.
 */
@Mojo(
    name = "depclean",
    defaultPhase = LifecyclePhase.PACKAGE,
    requiresDependencyCollection = ResolutionScope.TEST,
    requiresDependencyResolution = ResolutionScope.TEST,
    threadSafe = true)
public class DepCleanMojo extends AbstractMojo {

  /** The Maven project to analyze. */
  @Parameter(defaultValue = "${project}", readonly = true)
  @SuppressWarnings("NullAway") // Injected by Maven
  private MavenProject project;

  /** The Maven session to analyze. */
  @Parameter(defaultValue = "${session}", readonly = true)
  @SuppressWarnings("NullAway") // Injected by Maven
  private MavenSession session;

  /**
   * If this is true, DepClean creates a debloated version of the pom without unused dependencies,
   * called "pom-debloated.xml", in root of the project.
   */
  @Parameter(property = "createPomDebloated", defaultValue = "false")
  private boolean createPomDebloated;

  /**
   * If this is true, DepClean creates a JSON file with the result of the analysis. The file is
   * called "depclean-results.json" and it is located in /target.
   */
  @Parameter(property = "createResultJson", defaultValue = "false")
  private boolean createResultJson;

  /**
   * If this is true, DepClean creates a CSV file with the static call graph between classes, one
   * line per edge with the columns: OriginClass,TargetClass,TargetDependency (the dependency the
   * target class belongs to). The file is called "depclean-callgraph.csv" and it is located in
   * /target. It is only written together with the JSON result, i.e. when {@code createResultJson}
   * is also true.
   */
  @Parameter(property = "createCallGraphCsv", defaultValue = "false")
  private boolean createCallGraphCsv;

  /**
   * If this is true, the JSON file created with {@code createResultJson} lists every class of each
   * dependency ({@code allTypes}) and every class the project uses ({@code usedTypes}). By default
   * they are only counted ({@code typeCount}, {@code usedTypeCount}), because the lists make the
   * file several megabytes big on a typical project.
   */
  @Parameter(property = "includeTypeLists", defaultValue = "false")
  private boolean includeTypeLists;

  /**
   * If this is true, DepClean runs the analysis in a separate, short-lived JVM instead of the JVM
   * of the build. Useful for large multi-module builds with tight memory limits: the analysis of
   * every module is reclaimed by the operating system when the module is done.
   */
  @Parameter(property = "forkJvm", defaultValue = "false")
  private boolean forkJvm;

  /**
   * Add a list of regular expressions matching dependencies to be ignored by DepClean during the
   * analysis and considered as used dependencies. Useful to override incomplete result caused by
   * bytecode-level analysis. Each pattern is matched (case-insensitively) against the whole <code>
   * groupId:artifactId:version:scope</code> coordinate, e.g. <code>com.google.guava.*</code>.
   */
  @Parameter(property = "ignoreDependencies")
  @SuppressWarnings("NullAway") // Injected by Maven
  private Set<String> ignoreDependencies;

  /** Ignore dependencies with specific scopes from the DepClean analysis. */
  @Parameter(property = "ignoreScopes")
  @SuppressWarnings("NullAway") // Injected by Maven
  private Set<String> ignoreScopes;

  /**
   * If this is true, DepClean will not analyze the test sources in the project, and, therefore, the
   * dependencies that are only used for testing will be considered unused. This property is useful
   * to detect dependencies that have a compile scope but are only used during testing. Hence, these
   * dependencies should have a test scope.
   */
  @Parameter(property = "ignoreTests", defaultValue = "false")
  private boolean ignoreTests;

  /**
   * If this is true, and DepClean reported any unused direct dependency in the dependency tree,
   * then the project's build fails immediately after running DepClean.
   */
  @Parameter(property = "failIfUnusedDirect", defaultValue = "false")
  private boolean failIfUnusedDirect;

  /**
   * If this is true, and DepClean reported any unused transitive dependency in the dependency tree,
   * then the project's build fails immediately after running DepClean.
   */
  @Parameter(property = "failIfUnusedTransitive", defaultValue = "false")
  private boolean failIfUnusedTransitive;

  /**
   * If this is true, and DepClean reported any unused inherited direct dependency (declared in a
   * parent POM) in the dependency tree, then the project's build fails immediately after running
   * DepClean.
   */
  @Parameter(property = "failIfUnusedInheritedDirect", defaultValue = "false")
  private boolean failIfUnusedInheritedDirect;

  /**
   * If this is true, and DepClean reported any unused inherited transitive dependency (pulled in
   * through a parent POM's dependencies) in the dependency tree, then the project's build fails
   * immediately after running DepClean.
   */
  @Parameter(property = "failIfUnusedInheritedTransitive", defaultValue = "false")
  private boolean failIfUnusedInheritedTransitive;

  /** Skip plugin execution completely. */
  @Parameter(property = "skipDepClean", defaultValue = "false")
  private boolean skipDepClean;

  /** To build the dependency graph. */
  @Inject
  @SuppressWarnings({
    "NullAway",
    "java:S6813"
  }) // injected by Maven into a field, not through a constructor
  private DependencyGraphBuilder dependencyGraphBuilder;

  @Override
  public final void execute() throws MojoExecutionException {
    try {
      ProjectDependencyAnalysis analysis =
          new DepCleanManager(
                  new MavenDependencyManager(getLog(), project, session, dependencyGraphBuilder),
                  AnalysisOptions.builder()
                      .skipDepClean(skipDepClean)
                      .ignoreTests(ignoreTests)
                      .ignoreScopes(ignoreScopes)
                      .ignoreDependencies(ignoreDependencies)
                      .failIfUnusedDirect(failIfUnusedDirect)
                      .failIfUnusedTransitive(failIfUnusedTransitive)
                      .failIfUnusedInheritedDirect(failIfUnusedInheritedDirect)
                      .failIfUnusedInheritedTransitive(failIfUnusedInheritedTransitive)
                      .createPomDebloated(createPomDebloated)
                      .createResultJson(createResultJson)
                      .createCallGraphCsv(createCallGraphCsv)
                      .includeTypeLists(includeTypeLists)
                      .forkJvm(forkJvm)
                      .build())
              .execute();
      if (analysis != null) {
        writeSnapshot(analysis);
      }
    } catch (AnalysisFailureException | IOException e) {
      throw new MojoExecutionException(e.getMessage(), e);
    }
  }

  /** Persists the result so that {@code depclean:report} can reuse it instead of re-analyzing. */
  private void writeSnapshot(ProjectDependencyAnalysis analysis) throws IOException {
    AnalysisSnapshotFile snapshotFile =
        new AnalysisSnapshotFile(Paths.get(project.getBuild().getDirectory()));
    String inputsFingerprint =
        AnalysisInputs.fingerprint(
            project.getFile().toPath(),
            AnalysisInputs.classDirectories(
                Paths.get(project.getBuild().getOutputDirectory()),
                Paths.get(project.getBuild().getTestOutputDirectory()),
                ignoreTests),
            AnalysisInputs.resolvedCoordinates(project));
    snapshotFile.write(
        AnalysisSnapshot.from(
            analysis,
            new AnalysisSnapshot.Settings(ignoreTests, ignoreScopes, ignoreDependencies),
            inputsFingerprint));
    getLog().info("Analysis snapshot written to " + snapshotFile.getPath());
  }
}
