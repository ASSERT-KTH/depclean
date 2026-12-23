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

package se.kth.depclean.report;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.project.MavenProject;
import se.kth.depclean.wrapper.MavenDependencyManager;

/** Tracks analysis inputs by content so identical recompilations can reuse the report. */
public final class AnalysisInputs {

  private AnalysisInputs() {}

  /**
   * The class directories an analysis actually reads. Test classes are only an input when tests are
   * analysed, so with {@code ignoreTests} they must not invalidate a stored snapshot either.
   *
   * @param classDirectory the compiled main class directory
   * @param testClassDirectory the compiled test class directory
   * @param ignoreTests whether the analysis skips the test classes
   * @return the directories to fingerprint
   * @deprecated For report reuse, use {@link #fingerprint(MavenProject, MavenDependencyManager,
   *     boolean)} to include all input roots.
   */
  // Retain the public API until a major release. Java 8 lacks @Deprecated(since).
  @SuppressWarnings({"java:S1133", "java:S6355"})
  @Deprecated
  public static List<Path> classDirectories(
      Path classDirectory, Path testClassDirectory, boolean ignoreTests) {
    List<Path> directories = new ArrayList<>();
    directories.add(classDirectory);
    if (!ignoreTests) {
      directories.add(testClassDirectory);
    }
    return directories;
  }

  /**
   * The coordinates of the dependencies Maven resolved for the project, as {@code
   * groupId:artifactId:version:scope}. They are what an analysis reads from the dependency tree, so
   * they belong to its inputs: a version that comes from a parent POM, an activated settings
   * profile or a command line property changes the analysis even though this project's POM does not
   * change.
   *
   * @param project the Maven project whose resolved dependencies to describe
   * @return one coordinate per resolved dependency, in no particular order
   * @deprecated These coordinates omit classifiers and contents. Use {@link
   *     #fingerprint(MavenProject, MavenDependencyManager, boolean)} for report reuse.
   */
  // Retain the public API until a major release. Java 8 lacks @Deprecated(since).
  @SuppressWarnings({"java:S1133", "java:S6355"})
  @Deprecated
  public static List<String> resolvedCoordinates(MavenProject project) {
    List<String> coordinates = new ArrayList<>();
    for (Artifact artifact : project.getArtifacts()) {
      coordinates.add(
          String.join(
              ":",
              artifact.getGroupId(),
              artifact.getArtifactId(),
              artifact.getVersion(),
              artifact.getScope()));
    }
    return coordinates;
  }

  /** Fingerprints source imports, resources, processors, class roots and resolved artifacts. */
  public static String fingerprint(
      MavenProject project, MavenDependencyManager manager, boolean ignoreTests)
      throws IOException {
    // A generated root can also be registered as a resource directory.
    Set<Path> directories = new LinkedHashSet<>(manager.getOutputDirectories());
    directories.addAll(manager.getSourceDirectories());
    directories.addAll(new TreeSet<>(manager.getResourcesDirectories()));
    if (!ignoreTests) {
      directories.addAll(manager.getTestOutputDirectories());
      directories.addAll(manager.getTestDirectories());
      directories.addAll(new TreeSet<>(manager.getTestResourcesDirectories()));
    }
    List<String> inputs = new ArrayList<>(manager.collectUsedClassesFromProcessors());
    List<Path> reactorOutputs = new ArrayList<>();
    for (Artifact artifact : project.getArtifacts()) {
      String id = artifact.getId() + ":" + artifact.getScope();
      File file = artifact.getFile();
      if (file != null && file.isFile()) {
        MessageDigest content = sha256();
        updateFile(content, file.toPath());
        id += ":" + hex(content.digest());
      } else if (file != null && file.isDirectory()) {
        reactorOutputs.add(file.toPath());
        id += ":" + file;
      }
      inputs.add(id);
    }
    Collections.sort(reactorOutputs);
    directories.addAll(reactorOutputs);
    return fingerprint(project.getFile().toPath(), directories, inputs);
  }

  /**
   * Computes the SHA-256 fingerprint of the POM, of Java sources, XML resources and class files
   * under the given directories and of the given resolved dependency coordinates. Missing
   * directories and an empty coordinate list contribute nothing.
   *
   * @param pom the project POM
   * @param classDirectories the compiled main and test class directories
   * @param resolvedCoordinates the resolved dependency coordinates, in any order
   * @return a lowercase hexadecimal digest
   */
  @SuppressWarnings("java:S6204") // Stream.toList() is Java 16+, the plugin targets Java 8
  public static String fingerprint(
      Path pom, Collection<Path> classDirectories, Collection<String> resolvedCoordinates)
      throws IOException {
    MessageDigest digest = sha256();
    updateFile(digest, pom);
    for (Path directory : classDirectories) {
      if (!Files.isDirectory(directory)) {
        continue;
      }
      digest.update(directory.toString().getBytes(StandardCharsets.UTF_8));
      digest.update((byte) 0);
      for (Path file : analysisFiles(directory)) {
        // The relative path makes renames and moves visible, not just content changes
        digest.update(directory.relativize(file).toString().getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
        updateFile(digest, file);
      }
    }
    // Sorted, so that a different iteration order of the dependency graph does not invalidate a
    // snapshot that describes the very same dependencies
    for (String coordinate : resolvedCoordinates.stream().sorted().collect(Collectors.toList())) {
      digest.update(coordinate.getBytes(StandardCharsets.UTF_8));
      digest.update((byte) 0);
    }
    return hex(digest.digest());
  }

  private static void updateFile(MessageDigest digest, Path file) throws IOException {
    digest.update(ByteBuffer.allocate(Long.BYTES).putLong(Files.size(file)).array());
    try (InputStream in = Files.newInputStream(file)) {
      byte[] buffer = new byte[8192];
      int count;
      while ((count = in.read(buffer)) != -1) {
        digest.update(buffer, 0, count);
      }
    }
  }

  @SuppressWarnings("java:S6204") // Stream.toList() is Java 16+, the plugin targets Java 8
  private static List<Path> analysisFiles(Path directory) throws IOException {
    try (Stream<Path> files = Files.walk(directory)) {
      return files
          .filter(Files::isRegularFile)
          .filter(path -> isInput(path))
          .sorted()
          .collect(Collectors.toList());
    } catch (UncheckedIOException e) {
      throw e.getCause();
    }
  }

  private static boolean isInput(Path path) {
    String name = path.getFileName().toString();
    return name.endsWith(".java")
        || name.endsWith(".class")
        || name.endsWith(".xml")
        || name.endsWith(".imports")
        || path.toString().replace('\\', '/').contains("/META-INF/services/");
  }

  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is mandatory on every JVM", e);
    }
  }

  private static String hex(byte[] bytes) {
    StringBuilder builder = new StringBuilder(bytes.length * 2);
    for (byte b : bytes) {
      builder
          .append(Character.forDigit((b >> 4) & 0xF, 16))
          .append(Character.forDigit(b & 0xF, 16));
    }
    return builder.toString();
  }
}
