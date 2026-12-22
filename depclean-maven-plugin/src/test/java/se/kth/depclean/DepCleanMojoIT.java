package se.kth.depclean;

import static com.soebes.itf.extension.assertj.MavenITAssertions.assertThat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soebes.itf.jupiter.extension.MavenJupiterExtension;
import com.soebes.itf.jupiter.extension.MavenTest;
import com.soebes.itf.jupiter.maven.MavenExecutionResult;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.io.FileUtils;
import org.apache.maven.model.Model;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.apache.maven.model.io.xpp3.MavenXpp3Writer;
import org.assertj.core.api.ListAssert;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This class executes integration tests against the DepCleanMojo. The projects used for testing are
 * in src/test/resources-its/se/kth/depclean/DepCleanMojoIT. The results of the DepClean executions
 * for each project are in target/maven-it/se/kth/depclean/DepCleanMojoIT.
 *
 * <p>
 *
 * @see <a
 *     https://khmarbaise.github.io/maven-it-extension/itf-documentation/background/background.html#_assertions_in_maven_tests</a>
 */
@MavenJupiterExtension
public class DepCleanMojoIT {

  private static final Logger log = LoggerFactory.getLogger(DepCleanMojoIT.class);

  /**
   * Maven 4 routes everything a plugin writes to standard output through its logger, so each line
   * of the DepClean report arrives as {@code [INFO] [stdout] <line>} there, whereas Maven 3 passes
   * it through verbatim.
   */
  private static final String MAVEN_4_STDOUT_PREFIX = "[INFO] [stdout] ";

  /**
   * Asserts that the build succeeded and returns its standard output, normalized across Maven
   * versions.
   */
  private static ListAssert<String> assertThatStdout(MavenExecutionResult result) {
    assertThat(result).isSuccessful();
    try {
      List<String> lines =
          Files.readAllLines(result.getMavenLog().getStdout(), StandardCharsets.UTF_8).stream()
              .map(DepCleanMojoIT::withoutStdoutPrefix)
              .toList();
      return assertThat(lines);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String withoutStdoutPrefix(String line) {
    return line.startsWith(MAVEN_4_STDOUT_PREFIX)
        ? line.substring(MAVEN_4_STDOUT_PREFIX.length())
        : line;
  }

  @MavenTest
  void empty_project(MavenExecutionResult result) {
    log.trace("Test that DepClean runs in an empty Maven project");
    assertThat(result).isSuccessful(); // should pass
  }

  @MavenTest
  void used_java_record(MavenExecutionResult result) {
    log.trace("Test that DepClean identifies dependency used in Java record");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [1]: ",
            "	commons-io:commons-io:2.22.0:compile (594 KB)",
            "USED TRANSITIVE DEPENDENCIES [0]: ",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]: ",
            "	org.apache.commons:commons-compress:1.28.0:compile (1 MB)",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [2]: ",
            "	org.apache.commons:commons-lang3:3.18.0:compile (686 KB)",
            "	commons-codec:commons-codec:1.19.0:compile (365 KB)",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [0]: ");
  }

  @MavenTest
  void property_in_dependency_coordinates(MavenExecutionResult result) {
    log.trace(
        "Test that DepClean does not crash when dependency coordinates use property placeholders"
            + " (issue #399)");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [1]: ",
            "	commons-io:commons-io:2.22.0:compile (594 KB)",
            "USED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [0]: ");
  }

  @MavenTest
  void reactor_state_does_not_leak(MavenExecutionResult result) {
    log.trace(
        "Test that the analysis of one module of a reactor build does not leak into the analysis"
            + " of the next one");
    // The first module uses commons-io, the second one only declares it. Without resetting the
    // shared call graph between the analyses, the classes used by the first module are still
    // reachable when the second module is analyzed, so commons-io would be wrongly reported as
    // used there, and the first two lines asserted below would not be printed at all.
    assertThatStdout(result)
        .contains(
            "USED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]: ",
            "\tcommons-io:commons-io:2.22.0:compile (594 KB)");
  }

  @MavenTest
  void spring_xml_bean_used(MavenExecutionResult result) {
    log.trace(
        "Test that a dependency only referenced in a Spring XML configuration is considered used"
            + " (issue #78)");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [1]: ",
            "	commons-io:commons-io:2.22.0:compile (594 KB)",
            "USED TRANSITIVE DEPENDENCIES [0]: ",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]: ",
            "	com.fasterxml.jackson.core:jackson-databind:2.22.4:compile (1 MB)",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [2]: ",
            "	com.fasterxml.jackson.core:jackson-core:2.22.4:compile (585 KB)",
            "	com.fasterxml.jackson.core:jackson-annotations:2.22:compile (82 KB)",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [0]: ");
  }

  @MavenTest
  void web_xml_classes_used(MavenExecutionResult result) {
    log.trace(
        "Test that a dependency only referenced in WEB-INF/web.xml is considered used"
            + " (issue #81)");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [1]: ",
            "	org.springframework:spring-web:7.0.9:compile (2 MB)",
            // what the servlet class named in web.xml needs to be loaded
            "USED TRANSITIVE DEPENDENCIES [4]: ",
            "	org.springframework:spring-core:7.0.9:compile (1 MB)",
            "	org.springframework:spring-beans:7.0.9:compile (906 KB)",
            "	commons-logging:commons-logging:1.3.5:compile (72 KB)",
            "	org.jspecify:jspecify:1.0.0:compile (3 KB)",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [0]: ");
  }

  @MavenTest
  void all_dependencies_unused(MavenExecutionResult result) {
    log.trace("Test that DepClean identifies all dependencies as unused");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [0]: ",
            "USED TRANSITIVE DEPENDENCIES [0]: ",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [3]: ",
            "	com.google.guava:guava:33.7.2-jre:compile (2 MB)",
            "	com.fasterxml.jackson.core:jackson-databind:2.22.4:compile (1 MB)",
            "	commons-io:commons-io:2.22.0:compile (594 KB)",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [7]: ",
            "	com.fasterxml.jackson.core:jackson-core:2.22.4:compile (585 KB)",
            "	com.fasterxml.jackson.core:jackson-annotations:2.22:compile (82 KB)",
            "	com.google.errorprone:error_prone_annotations:2.50.0:compile (19 KB)",
            "	com.google.j2objc:j2objc-annotations:3.1:compile (16 KB)",
            "	com.google.guava:failureaccess:1.0.3:compile (10 KB)",
            "	org.jspecify:jspecify:1.0.1:compile (2 KB)",
            "	com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava:compile (2 KB)",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [0]: ");
  }

  @MavenTest
  void all_dependencies_used(MavenExecutionResult result) {
    log.trace("Test that DepClean identifies all dependencies as used");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [5]: ",
            "	org.projectlombok:lombok:1.18.48:compile (1 MB)",
            "	org.apache.commons:commons-lang3:3.21.0:compile (731 KB)",
            "	commons-io:commons-io:2.22.0:compile (594 KB)",
            "	commons-codec:commons-codec:1.23.0:compile (430 KB)",
            "	org.kohsuke.metainf-services:metainf-services:1.11:compile (7 KB)",
            "USED TRANSITIVE DEPENDENCIES [0]: ",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [0]: ");
  }

  @MavenTest
  void used_indirectly(MavenExecutionResult result) {
    log.trace("Test that dependencies used indirectly (org.tukaani:xz is used indirectly)");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [2]: ",
            "	org.apache.commons:commons-compress:1.28.0:compile (1 MB)",
            "	org.tukaani:xz:1.12:compile (164 KB)",
            "USED TRANSITIVE DEPENDENCIES [1]: ",
            "	commons-io:commons-io:2.20.0:compile (550 KB)",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [2]: ",
            "	org.apache.commons:commons-lang3:3.18.0:compile (686 KB)",
            "	commons-codec:commons-codec:1.19.0:compile (365 KB)",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [0]: ");
  }

  @MavenTest
  void processor_used(MavenExecutionResult result) {
    log.trace("Test that DepClean runs in a Maven project with processors");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [1]: ",
            "	org.mapstruct:mapstruct-processor:1.6.3:provided (2 MB)",
            "USED TRANSITIVE DEPENDENCIES [1]: ",
            "	com.fasterxml.jackson.core:jackson-core:2.22.4:compile (585 KB)",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]: ",
            "	com.fasterxml.jackson.core:jackson-databind:2.22.4:compile (1 MB)",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [1]: ",
            "	com.fasterxml.jackson.core:jackson-annotations:2.22:compile (82 KB)",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [0]: ");
  }

  @MavenTest
  void json_should_be_correct(MavenExecutionResult result) throws IOException {
    log.trace("Test that DepClean creates a proper depclean-results.json file");
    File expectedJsonFile =
        new File("src/test/resources/DepCleanMojoResources/depclean-results.json");
    String expectedJsonContent =
        FileUtils.readFileToString(expectedJsonFile, StandardCharsets.UTF_8);
    File actualJsonFile =
        new File(
            "target/maven-it/se/kth/depclean/DepCleanMojoIT/json_should_be_correct"
                + "/project/target/depclean-results.json");
    assertThat(result).isSuccessful();
    String actualJsonContent = FileUtils.readFileToString(actualJsonFile, StandardCharsets.UTF_8);
    Assertions.assertEquals(normalize(expectedJsonContent), normalize(actualJsonContent));
  }

  @MavenTest
  void test_only_and_aggregator_reported(MavenExecutionResult result) throws IOException {
    log.trace(
        "Test that DepClean reports the dependencies only the tests use, the aggregators, and why"
            + " each dependency is used (issue #586)");
    assertThatStdout(result)
        .contains(
            "USED DIRECT DEPENDENCIES [1]: ",
            "\tcommons-io:commons-io:2.22.0:compile (594 KB)",
            // junit-jupiter has no classes of its own: it keeps its classification...
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]: ",
            "USED ONLY BY THE TESTS, CAN BE DECLARED WITH THE TEST SCOPE [1]: ",
            // ...and is reported as an aggregator, with how much of what it brings is used
            "AGGREGATORS, DECLARED DEPENDENCIES WITHOUT CLASSES OF THEIR OWN [1]: ",
            "\torg.junit.jupiter:junit-jupiter:6.0.3:test: 7 of 8 dependencies it brings are used");

    JsonObject root =
        JsonParser.parseString(
                FileUtils.readFileToString(
                    new File(
                        "target/maven-it/se/kth/depclean/DepCleanMojoIT"
                            + "/test_only_and_aggregator_reported/project/target"
                            + "/depclean-results.json"),
                    StandardCharsets.UTF_8))
            .getAsJsonObject();

    JsonObject commonsIo = node(root, "commons-io");
    // the classes are counted, not listed
    assertThat(commonsIo.has("allTypes")).isFalse();
    assertThat(commonsIo.has("usedTypes")).isFalse();
    assertThat(commonsIo.get("typeCount").getAsInt()).isPositive();
    assertThat(commonsIo.get("usedOnlyByTests").getAsBoolean()).isTrue();
    assertThat(strings(commonsIo.getAsJsonObject("usage"), "testClasses"))
        .containsExactly("MainTest");
    assertThat(strings(commonsIo.getAsJsonObject("usage"), "mainClasses")).isEmpty();

    JsonObject junitJupiter = node(root, "junit-jupiter");
    assertThat(junitJupiter.get("status").getAsString()).isEqualTo("bloated");
    assertThat(junitJupiter.getAsJsonObject("aggregator").get("dependencies").getAsInt())
        .isEqualTo(8);
    // all but junit-jupiter-params
    assertThat(junitJupiter.getAsJsonObject("aggregator").get("usedDependencies").getAsInt())
        .isEqualTo(7);

    // the API is referenced by the test, the engine is the provider of a service
    assertThat(strings(node(root, "junit-jupiter-api").getAsJsonObject("usage"), "testClasses"))
        .containsExactly("MainTest");
    assertThat(strings(node(root, "junit-jupiter-engine").getAsJsonObject("usage"), "services"))
        .containsExactly("org.junit.platform.engine.TestEngine");
  }

  @MavenTest
  void json_with_type_lists(MavenExecutionResult result) throws IOException {
    log.trace("Test that includeTypeLists lists the classes in depclean-results.json (issue #586)");
    assertThat(result).isSuccessful();
    JsonObject commonsIo =
        node(
            JsonParser.parseString(
                    FileUtils.readFileToString(
                        new File(
                            "target/maven-it/se/kth/depclean/DepCleanMojoIT/json_with_type_lists"
                                + "/project/target/depclean-results.json"),
                        StandardCharsets.UTF_8))
                .getAsJsonObject(),
            "commons-io");

    assertThat(commonsIo.getAsJsonArray("allTypes")).hasSize(commonsIo.get("typeCount").getAsInt());
    assertThat(strings(commonsIo, "usedTypes"))
        .hasSize(commonsIo.get("usedTypeCount").getAsInt())
        .contains("org.apache.commons.io.IOUtils");
  }

  /** The first node of the JSON tree, depth first, with the given artifactId. */
  private static JsonObject node(JsonObject tree, String artifactId) {
    if (artifactId.equals(tree.get("artifactId").getAsString())) {
      return tree;
    }
    for (JsonElement child : tree.getAsJsonArray("children")) {
      try {
        return node(child.getAsJsonObject(), artifactId);
      } catch (IllegalArgumentException notThere) {
        // keep looking in the next child
      }
    }
    throw new IllegalArgumentException(artifactId + " is not in the tree");
  }

  private static List<String> strings(JsonObject object, String name) {
    List<String> values = new ArrayList<>();
    object.getAsJsonArray(name).forEach(value -> values.add(value.getAsString()));
    return values;
  }

  /**
   * Masks the jar sizes, which vary with the JDK that built the jars, and the line endings, which
   * are CRLF in a Windows checkout of the expected file.
   */
  private static String normalize(String json) {
    return json.replace("\r\n", "\n").replaceAll("\"size\": \\d+", "\"size\": 0");
  }

  @MavenTest
  void debloated_pom_is_correct(MavenExecutionResult result)
      throws IOException, XmlPullParserException {
    log.trace("Test that DepClean creates a proper pom-debloated.xml file");
    String path =
        "target/maven-it/se/kth/depclean/DepCleanMojoIT/debloated_pom_is_correct/project/pom-debloated.xml";
    File generatedPomDebloated = new File(path);
    assertThatStdout(result)
        .contains(
            "[INFO] Starting debloating POM file...",
            // jackson-annotations is used: the jackson-databind classes that the project
            // references cannot be linked without it
            "[INFO] Adding 2 used transitive dependencies as direct dependencies.",
            "[INFO] Removing 1 unused direct dependency.",
            // jackson-core and jackson-annotations are managed at their resolved version:
            // the debloated pom leaves their version to the management (issue #599)
            "[INFO] Adding com.fasterxml.jackson.core:jackson-core:managed:compile",
            "[INFO] Adding org.mapstruct:mapstruct-processor:1.6.3:provided",
            "[INFO] Adding com.fasterxml.jackson.core:jackson-databind:2.22.4:compile",
            "[INFO] Adding com.fasterxml.jackson.core:jackson-annotations:managed:compile",
            "[INFO] POM debloated successfully",
            "[INFO] pom-debloated.xml file created in: " + generatedPomDebloated.getAbsolutePath());
    Assertions.assertTrue(generatedPomDebloated.exists());
    assertThat(normalizedPom(generatedPomDebloated))
        .isEqualTo(
            normalizedPom(new File("src/test/resources/DepCleanMojoResources/pom-debloated.xml")));
  }

  @MavenTest
  void debloated_pom_excludes_unused_transitive(MavenExecutionResult result)
      throws IOException, XmlPullParserException {
    log.trace(
        "Test that pom-debloated.xml excludes the unused transitive dependencies of a used direct"
            + " dependency (issue #589)");
    File generatedPomDebloated =
        new File(
            "target/maven-it/se/kth/depclean/DepCleanMojoIT/debloated_pom_excludes_unused_transitive"
                + "/project/pom-debloated.xml");
    assertThatStdout(result)
        .contains(
            "USED DIRECT DEPENDENCIES [1]: ",
            "\torg.apache.commons:commons-compress:1.28.0:compile (1 MB)",
            "USED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [3]: ",
            "[INFO] Starting debloating POM file...",
            "[INFO] Excluding 3 unused transitive dependencies one-by-one.",
            "[INFO] Adding org.apache.commons:commons-compress:1.28.0:compile",
            "[INFO] Excluding commons-io:commons-io from org.apache.commons:commons-compress:1.28.0",
            "[INFO] Excluding org.apache.commons:commons-lang3"
                + " from org.apache.commons:commons-compress:1.28.0",
            "[INFO] Excluding commons-codec:commons-codec"
                + " from org.apache.commons:commons-compress:1.28.0",
            "[INFO] POM debloated successfully");
    // The exclusions come from a set, so their order in the pom is not specified.
    assertThat(readPom(generatedPomDebloated).getDependencies())
        .singleElement()
        .satisfies(dependency -> {
          assertThat(dependency.getGroupId()).isEqualTo("org.apache.commons");
          assertThat(dependency.getArtifactId()).isEqualTo("commons-compress");
          assertThat(dependency.getVersion()).isEqualTo("1.28.0");
          assertThat(dependency.getScope()).isEqualTo("compile");
          assertThat(dependency.getExclusions())
              .extracting(exclusion -> exclusion.getGroupId() + ":" + exclusion.getArtifactId())
              .containsExactlyInAnyOrder(
                  "commons-io:commons-io",
                  "org.apache.commons:commons-lang3",
                  "commons-codec:commons-codec");
        });
  }

  private static Model readPom(File pom) throws IOException, XmlPullParserException {
    try (InputStream in = Files.newInputStream(pom.toPath())) {
      return new MavenXpp3Reader().read(in);
    }
  }

  /**
   * Re-serializes a pom with the model writer on the test classpath. Maven 3 and Maven 4 format the
   * written pom differently (attribute order, property order), so the raw text cannot be compared
   * across the Maven versions the ITs run on, whereas the model content can.
   */
  private static String normalizedPom(File pom) throws IOException, XmlPullParserException {
    StringWriter out = new StringWriter();
    new MavenXpp3Writer().write(out, readPom(pom));
    return out.toString();
  }

  @MavenTest
  @Disabled(
      "the fixture inherits commons-math-parent, whose apache-rat check rejects its unlicensed sources")
  void unused_inherited_exists(MavenExecutionResult result) {
    log.trace(
        "Test that DepClean detects unused inherited dependencies in a Maven project with a parent");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [0]: ",
            "USED TRANSITIVE DEPENDENCIES [1]: ",
            "	com.fasterxml.jackson.core:jackson-core:2.18.9:compile (574 KB)",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [1]: ",
            "	org.junit.jupiter:junit-jupiter-api:5.9.1:test (202 KB)",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]: ",
            "	com.fasterxml.jackson.core:jackson-databind:2.18.9:compile (1 MB)",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [1]: ",
            "	com.fasterxml.jackson.core:jackson-annotations:2.18.9:compile (76 KB)",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [2]: ",
            "	org.junit.vintage:junit-vintage-engine:5.9.1:test (65 KB)",
            "	org.junit.jupiter:junit-jupiter:5.9.1:test (6 KB)",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [8]: ",
            "	org.junit.jupiter:junit-jupiter-params:5.9.1:test (565 KB)",
            "	junit:junit:4.13.2:test (375 KB)",
            "	org.junit.jupiter:junit-jupiter-engine:5.9.1:test (240 KB)",
            "	org.junit.platform:junit-platform-engine:1.9.1:test (183 KB)",
            "	org.junit.platform:junit-platform-commons:1.9.1:test (100 KB)",
            "	org.hamcrest:hamcrest-core:1.3:test (43 KB)",
            "	org.opentest4j:opentest4j:1.2.0:test (7 KB)",
            "	org.apiguardian:apiguardian-api:1.1.2:test (6 KB)");
  }

  @MavenTest
  @Disabled(
      "the fixture inherits commons-math-parent, whose apache-rat check rejects its unlicensed sources")
  void ignored_scopes(MavenExecutionResult result) {
    log.trace(
        "Test that DepClean ignores dependencies (considers them as used) with the ignored scopes");
    assertThatStdout(result)
        .contains(
            "-------------------------------------------------------",
            " D E P C L E A N   A N A L Y S I S   R E S U L T S",
            "-------------------------------------------------------",
            "USED DIRECT DEPENDENCIES [2]: ",
            "	com.fasterxml.jackson.core:jackson-core:2.18.9:compile (574 KB)",
            "	commons-io:commons-io:2.20.0:test (550 KB)",
            "USED TRANSITIVE DEPENDENCIES [2]: ",
            "	com.fasterxml.jackson.core:jackson-core:2.18.9:provided (574 KB)",
            "	com.fasterxml.jackson.core:jackson-annotations:2.18.9:provided (76 KB)",
            "USED INHERITED DIRECT DEPENDENCIES [0]: ",
            "USED INHERITED TRANSITIVE DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]: ",
            "	com.google.guava:guava:31.0.1-jre:compile (2 MB)",
            "POTENTIALLY UNUSED TRANSITIVE DEPENDENCIES [6]: ",
            "	org.checkerframework:checker-qual:3.12.0:compile (203 KB)",
            "	com.google.code.findbugs:jsr305:3.0.2:compile (19 KB)",
            "	com.google.errorprone:error_prone_annotations:2.7.1:compile (14 KB)",
            "	com.google.j2objc:j2objc-annotations:1.3:compile (8 KB)",
            "	com.google.guava:failureaccess:1.0.1:compile (4 KB)",
            "	com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava:compile (2 KB)",
            "POTENTIALLY UNUSED INHERITED DIRECT DEPENDENCIES [0]: ",
            "POTENTIALLY UNUSED INHERITED TRANSITIVE DEPENDENCIES [0]: ");
  }
}
