package se.kth.depclean.core.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import se.kth.depclean.core.analysis.ProjectContextCreator;

class DependencyTest {

  @Test
  void distinguishesCoordinatesWithCollidingHashes() {
    Dependency first = new Dependency("org.example", "Aa", "1", null);
    Dependency second = new Dependency("org.example", "BB", "1", null);
    assertThat(first.hashCode()).isEqualTo(second.hashCode());
    assertThat(first).isNotEqualTo(second);
  }

  @Test
  void resolvesEqualCoordinatesAcrossDifferentFilesAndKeepsScopesDistinct(@TempDir Path dir) {
    Dependency compile = new Dependency("org.example", "lib", "1", "compile", dir.toFile());
    Dependency test = new Dependency("org.example", "lib", "1", "test", null);
    var dependencies = java.util.Set.of(compile, test);
    assertThat(dependencies)
        .contains(new Dependency("org.example", "lib", "1", "compile", null), test)
        .doesNotContain(new Dependency("org.example", "lib", "1", null));
  }

  @Test
  void listsClassesOnlyOnFirstAccess(@TempDir Path directory) throws IOException {
    Dependency dependency = new Dependency("org.example", "lib", "1", directory.toFile());
    Path file = Files.createFile(directory.resolve("Example.class"));
    assertThat(dependency.getRelatedClasses()).containsExactly(new ClassName("Example"));
    Files.delete(file);
    assertThat(dependency.getRelatedClasses()).containsExactly(new ClassName("Example"));
  }

  @Test
  void shouldGetRelatedClasses() {
    final Dependency dependency = ProjectContextCreator.COMMONS_IO_DEPENDENCY;

    assertThat(dependency.getRelatedClasses()).hasSize(123);
  }
}
