package se.kth.depclean.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Unit tests for {@link AnalysisInputs}. */
class AnalysisInputsTest {

  @TempDir Path projectDir;

  private Path pom;
  private Path classes;
  private Path testClasses;
  private List<Path> classDirectories;

  @BeforeEach
  void setUp() throws IOException {
    pom = write(projectDir.resolve("pom.xml"), "<project/>");
    classes = Files.createDirectories(projectDir.resolve("target/classes"));
    testClasses = Files.createDirectories(projectDir.resolve("target/test-classes"));
    write(classes.resolve("Foo.class"), "foo");
    write(classes.resolve("sub/Bar.class"), "bar");
    write(testClasses.resolve("FooTest.class"), "foo-test");
    classDirectories = Arrays.asList(classes, testClasses);
  }

  @Test
  @SuppressWarnings("deprecation") // Binary clients of 2.4.1 still expect four components.
  void legacyCoordinatesKeepTheirOriginalFormat() {
    MavenProject project = new MavenProject();
    project.setArtifacts(
        Collections.singleton(
            new DefaultArtifact(
                "example", "lib", "1", "test", "jar", "extra", new DefaultArtifactHandler("jar"))));
    assertThat(AnalysisInputs.resolvedCoordinates(project)).containsExactly("example:lib:1:test");
  }

  @Test
  void tracksNonBytecodeInputsAndRootChanges() throws IOException {
    for (String name :
        List.of(
            "App.java",
            "beans.xml",
            "META-INF/services/example.Service",
            "AutoConfiguration.imports")) {
      Path input = write(classes.resolve(name), "before");
      String original = fingerprint();
      write(input, "after");
      assertThat(fingerprint()).as(name).isNotEqualTo(original);
    }
    String before = fingerprint();
    Files.move(classes.resolve("Foo.class"), testClasses.resolve("Foo.class"));
    assertThat(fingerprint()).isNotEqualTo(before);
  }

  @Test
  void isStableAcrossRuns() throws IOException {
    assertThat(fingerprint()).isEqualTo(fingerprint()).hasSize(64).matches("[0-9a-f]+");
  }

  @Test
  void ignoresTimestampsOfUnchangedFiles() throws IOException {
    String before = fingerprint();
    // What a forked lifecycle does when it recompiles identical sources
    Files.setLastModifiedTime(
        classes.resolve("Foo.class"), FileTime.from(Instant.parse("2030-01-01T00:00:00Z")));

    assertThat(fingerprint()).isEqualTo(before);
  }

  @Test
  void changesWhenPomChanges() throws IOException {
    String before = fingerprint();
    write(pom, "<project><name>changed</name></project>");

    assertThat(fingerprint()).isNotEqualTo(before);
  }

  @Test
  void changesWhenAClassChanges() throws IOException {
    String before = fingerprint();
    write(testClasses.resolve("FooTest.class"), "changed");

    assertThat(fingerprint()).isNotEqualTo(before);
  }

  @Test
  void changesWhenAClassIsAddedOrMoved() throws IOException {
    String before = fingerprint();
    write(classes.resolve("Baz.class"), "baz");
    String added = fingerprint();
    Files.move(classes.resolve("Baz.class"), classes.resolve("sub/Baz.class"));

    assertThat(added).isNotEqualTo(before);
    assertThat(fingerprint()).isNotEqualTo(before).isNotEqualTo(added);
  }

  @Test
  @SuppressWarnings("deprecation") // Verify the directory contract published in 2.4.1.
  void ignoresTestClassesWhenTestsAreIgnored() throws IOException {
    List<Path> withoutTests = AnalysisInputs.classDirectories(classes, testClasses, true);
    assertThat(withoutTests).containsExactly(classes);
    assertThat(AnalysisInputs.classDirectories(classes, testClasses, false))
        .containsExactly(classes, testClasses);

    String before = AnalysisInputs.fingerprint(pom, withoutTests, Collections.emptyList());
    write(testClasses.resolve("FooTest.class"), "changed");

    assertThat(AnalysisInputs.fingerprint(pom, withoutTests, Collections.emptyList()))
        .isEqualTo(before);
  }

  @Test
  void ignoresNonClassFilesAndMissingDirectories() throws IOException {
    String before = fingerprint();
    write(classes.resolve("application.properties"), "key=value");

    assertThat(fingerprint()).isEqualTo(before);
    assertThat(
            AnalysisInputs.fingerprint(
                pom,
                Arrays.asList(classes, testClasses, projectDir.resolve("does-not-exist")),
                Collections.emptyList()))
        .isEqualTo(before);
    assertThat(AnalysisInputs.fingerprint(pom, Collections.emptyList(), Collections.emptyList()))
        .isNotEqualTo(before);
  }

  @Test
  void changesWhenResolvedCoordinatesChange() throws IOException {
    List<String> coordinates =
        Arrays.asList("junit:junit:4.13.2:test", "commons-io:commons-io:2.11.0:compile");

    assertThat(AnalysisInputs.fingerprint(pom, classDirectories, coordinates))
        .isNotEqualTo(fingerprint());
    assertThat(
            AnalysisInputs.fingerprint(
                pom, classDirectories, Arrays.asList("junit:junit:4.12:test")))
        .isNotEqualTo(AnalysisInputs.fingerprint(pom, classDirectories, coordinates));
  }

  @Test
  void ignoresCoordinateOrder() throws IOException {
    List<String> coordinates =
        Arrays.asList("junit:junit:4.13.2:test", "commons-io:commons-io:2.11.0:compile");
    List<String> reversed =
        Arrays.asList("commons-io:commons-io:2.11.0:compile", "junit:junit:4.13.2:test");

    assertThat(AnalysisInputs.fingerprint(pom, classDirectories, reversed))
        .isEqualTo(AnalysisInputs.fingerprint(pom, classDirectories, coordinates));
  }

  private String fingerprint() throws IOException {
    return AnalysisInputs.fingerprint(pom, classDirectories, Collections.emptyList());
  }

  private static Path write(Path file, String content) throws IOException {
    Files.createDirectories(file.getParent());
    return Files.write(file, content.getBytes(StandardCharsets.UTF_8));
  }
}
