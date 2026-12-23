package se.kth.depclean.core.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import se.kth.depclean.core.analysis.graph.ClassUsageGraph;
import se.kth.depclean.core.testing.Bytecode;

/** The analysis a forked JVM runs must produce the same graph as the in-process one. */
class ForkedAnalysisTest {

  @TempDir Path temp;

  private Path projectClasses;
  private Path libraryJar;
  private Path transitiveJar;

  @BeforeEach
  void compileFixture() {
    // transitive.jar  <-  library.jar  <-  project
    Path transitiveClasses =
        Bytecode.compile(
            temp.resolve("transitive"),
            Collections.emptyList(),
            "package t; public class Engine { public void start() { } }",
            "package t; public class Spare { }");
    transitiveJar = Bytecode.jar(temp.resolve("transitive.jar"), transitiveClasses);

    Path libraryClasses =
        Bytecode.compile(
            temp.resolve("library"),
            Collections.singletonList(transitiveJar),
            "package l; public class Car { public void drive() { new t.Engine().start(); } }",
            "package l; public class Unused { t.Spare spare; }");
    libraryJar = Bytecode.jar(temp.resolve("library.jar"), libraryClasses);

    projectClasses =
        Bytecode.compile(
            temp.resolve("project"),
            Collections.singletonList(libraryJar),
            "package app; public class Main { void run() { new l.Car().drive(); helper(); }"
                + " void helper() { new Helper(); } }",
            "package app; public class Helper { }");
  }

  @Test
  void theForkedAnalysisProducesTheSameGraphAsTheInProcessOne() throws Exception {
    ClassUsageGraph inProcess =
        new ClassUsageAnalyzer()
            .analyze(
                Collections.singletonList(projectClasses),
                Collections.emptyList(),
                classpath(),
                Collections.singleton("l.Unused"),
                Collections.emptySet());
    ClassUsageGraph forked =
        ForkedAnalysis.analyzeForked(
            Collections.singletonList(projectClasses),
            Collections.emptyList(),
            classpath(),
            Collections.singleton("l.Unused"),
            Collections.emptySet());

    assertThat(forked.getProjectClasses()).isEqualTo(inProcess.getProjectClasses());
    assertThat(forked.getMainEntryPoints()).isEqualTo(inProcess.getMainEntryPoints());
    assertThat(forked.getEntryPoints()).isEqualTo(inProcess.getEntryPoints());
    assertThat(forked.getUsagesPerClass()).isEqualTo(inProcess.getUsagesPerClass());
    assertThat(forked.getServiceProviders()).isEqualTo(inProcess.getServiceProviders());
    assertThat(forked.getReachableClasses()).isEqualTo(inProcess.getReachableClasses());
    // the graph the fixture builds: the project reaches l.Car and, through the root, l.Unused
    assertThat(forked.getReachableClasses()).contains("l.Car", "t.Engine", "l.Unused", "t.Spare");
  }

  @Test
  void theChildAnalyzesWhatTheInputDescribes() throws Exception {
    Path testClasses =
        Bytecode.compile(
            temp.resolve("test"),
            Collections.singletonList(libraryJar),
            "package ttest; public class TestMain { l.Car car; }");

    final String output =
        runChildWith(
            String.join(
                    "\n",
                    "mainDir\t" + projectClasses,
                    "testDir\t" + testClasses,
                    "cp\t" + libraryJar,
                    "cp\t" + transitiveJar,
                    "mainRoot\tl.Unused",
                    "testRoot\tapp.Helper")
                + "\n");

    // the project's main and test classes, and what the main roots and the tests reach
    assertThat(output)
        .contains("P\tapp.Main", "P\tapp.Helper", "P\tttest.TestMain")
        .contains("M\tapp.Main")
        .doesNotContain("M\tttest.TestMain")
        .contains("U\tapp.Main");
  }

  @Test
  void theChildRejectsInputItDoesNotUnderstand() throws Exception {
    assertThatThrownBy(() -> runChildWith("a line without a separator\n"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Malformed analysis input line");
    assertThatThrownBy(() -> runChildWith("bogus\tvalue\n"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unknown analysis input key");
  }

  @Test
  void rejectsTruncatedGraphRecords() {
    BufferedReader reader = new BufferedReader(new StringReader("P\tapp.Main\nU\n"));
    assertThatThrownBy(() -> ForkedAnalysis.readGraph(reader))
        .isInstanceOf(AnalysisFailureException.class)
        .hasMessageContaining("Malformed analysis output line: U");
  }

  private List<File> classpath() {
    return Arrays.asList(libraryJar.toFile(), transitiveJar.toFile());
  }

  /** Runs the child in this JVM with the given input and returns what it wrote. */
  private static String runChildWith(String input) throws Exception {
    final InputStream originalInput = System.in;
    final PrintStream originalOutput = System.out;
    final ByteArrayOutputStream captured = new ByteArrayOutputStream();
    try {
      System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
      System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
      ForkedAnalysis.main(new String[0]);
    } finally {
      System.setIn(originalInput);
      System.setOut(originalOutput);
    }
    return new String(captured.toByteArray(), StandardCharsets.UTF_8);
  }
}
