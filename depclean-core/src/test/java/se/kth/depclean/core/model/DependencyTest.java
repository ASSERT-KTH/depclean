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
