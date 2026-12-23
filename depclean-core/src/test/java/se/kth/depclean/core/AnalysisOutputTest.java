package se.kth.depclean.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.log4j.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import se.kth.depclean.core.analysis.AnalysisFailureException;
import se.kth.depclean.core.analysis.model.DebloatedDependency;
import se.kth.depclean.core.analysis.model.ProjectDependencyAnalysis;
import se.kth.depclean.core.fake.depmanager.AllDependenciesUsedDependencyManager;
import se.kth.depclean.core.fake.depmanager.NoDependencyUsedDependencyManager;

class AnalysisOutputTest {
  @TempDir Path build;

  @Test
  void promotesUsedTransitivesBeforeWritingAndProducesBothReports() throws Exception {
    List<String> steps = new ArrayList<>();
    var manager =
        new AllDependenciesUsedDependencyManager(Logger.getRootLogger()) {
          @Override
          public Path getBuildDirectory() {
            return build;
          }

          @Override
          public Debloater getDebloater(ProjectDependencyAnalysis analysis) {
            return new AbstractDebloater<String>(analysis) {
              @Override
              protected String toProviderDependency(DebloatedDependency dependency) {
                return dependency.getDependencyId();
              }

              @Override
              protected void setDependencies(List<String> dependencies) {
                assertThat(dependencies)
                    .containsExactlyInAnyOrder(
                        "commons-io", "commons-logging-api", "commons-lang3");
                steps.add("set");
              }

              @Override
              protected void logDependencies() {
                steps.add("log");
              }

              @Override
              protected void postProcessDependencies() {
                steps.add("restore versions");
              }

              @Override
              protected void writeFile() {
                steps.add("write");
              }
            };
          }

          @Override
          public String getTreeAsJson(
              ProjectDependencyAnalysis analysis,
              File csv,
              boolean createCsv,
              boolean includeTypes) {
            assertThat(csv).isEqualTo(build.resolve("depclean-callgraph.csv").toFile());
            assertThat(createCsv).isTrue();
            assertThat(includeTypes).isTrue();
            steps.add("report");
            return "{\"project\":\"sample\"}";
          }
        };
    var options =
        AnalysisOptions.builder()
            .createPomDebloated(true)
            .createResultJson(true)
            .createCallGraphCsv(true)
            .includeTypeLists(true)
            .build();
    new DepCleanManager(manager, options).execute();

    assertThat(steps).containsExactly("set", "log", "restore versions", "write", "report");
    assertThat(Files.readString(build.resolve("depclean-results.json")))
        .isEqualTo("{\"project\":\"sample\"}");
    assertThat(Files.readAllLines(build.resolve("depclean-callgraph.csv")))
        .containsExactly("OriginClass,TargetClass,TargetDependency");
  }

  @Test
  void rejectsUnusedInheritedTransitivesBeforeWritingAnyOutput() {
    var manager =
        new NoDependencyUsedDependencyManager(Logger.getRootLogger()) {
          @Override
          public Path getBuildDirectory() {
            return build;
          }

          @Override
          public Debloater getDebloater(ProjectDependencyAnalysis analysis) {
            throw new AssertionError("No build proposal should be requested");
          }
        };
    var options =
        AnalysisOptions.builder()
            .failIfUnusedInheritedTransitive(true)
            .createPomDebloated(true)
            .createResultJson(true)
            .build();
    assertThatThrownBy(() -> new DepCleanManager(manager, options).execute())
        .isInstanceOf(AnalysisFailureException.class)
        .hasMessageContaining("unused inherited transitive");
    assertThat(build).isEmptyDirectory();
  }

  @Test
  void propagatesWriteFailureWhenEveryDependencyIsUnused() throws Exception {
    var manager = new NoDependencyUsedDependencyManager(Logger.getRootLogger());
    var result = new DepCleanManager(manager, AnalysisOptions.builder().build()).execute();
    java.util.Objects.requireNonNull(result);
    assertThat(result.getUnusedDependencies())
        .extracting(DebloatedDependency::getDependencyId)
        .containsExactlyInAnyOrder("commons-io", "commons-lang3", "commons-logging-api");
    var writer =
        new AbstractDebloater<String>(result) {
          @Override
          protected String toProviderDependency(DebloatedDependency dependency) {
            throw new AssertionError("Unused dependencies should be omitted");
          }

          @Override
          protected void setDependencies(List<String> dependencies) {
            assertThat(dependencies).isEmpty();
          }

          @Override
          protected void logDependencies() {
            // No dependencies to display.
          }

          @Override
          protected void postProcessDependencies() {
            // There are no versions to restore.
          }

          @Override
          protected void writeFile() throws IOException {
            throw new IOException("read-only output");
          }
        };
    assertThatThrownBy(writer::write)
        .isInstanceOf(IOException.class)
        .hasMessage("read-only output");
  }

  @Test
  void forkedAndLocalAnalysisAgreeOnDependencyClassificationAndTypes() throws Exception {
    var manager = new AllDependenciesUsedDependencyManager(Logger.getRootLogger());
    var local = new DepCleanManager(manager, AnalysisOptions.builder().build()).execute();
    var forked =
        new DepCleanManager(manager, AnalysisOptions.builder().forkJvm(true).build()).execute();
    java.util.Objects.requireNonNull(local);
    java.util.Objects.requireNonNull(forked);
    assertThat(forked).isEqualTo(local).hasSameHashCodeAs(local);
    assertThat(forked.getDependencyUsages()).isEqualTo(local.getDependencyUsages());
  }
}
