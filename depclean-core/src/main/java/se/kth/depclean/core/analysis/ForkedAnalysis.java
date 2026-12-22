package se.kth.depclean.core.analysis;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import se.kth.depclean.core.analysis.graph.ClassUsageGraph;

/**
 * Runs the bytecode analysis in a separate, short-lived JVM.
 *
 * <p>A multi-module build analyzes every module in the same JVM: whatever the analysis of one
 * module still references keeps its memory alive until the collector gets around to releasing it.
 * Running each module's analysis in a child process that exits when the module is done lets the
 * operating system reclaim all of it, which is the stronger guarantee large builds need.
 *
 * <p>The parent pipes the analysis input — the directories, the classpath and the roots — to the
 * standard input of a child JVM running this class, and reads the resulting {@link ClassUsageGraph}
 * back from its standard output; what the child reports goes to its standard error. The child runs
 * the same {@link ClassUsageAnalyzer} an in-process analysis runs. Nothing is written to disk.
 */
public final class ForkedAnalysis {

  private ForkedAnalysis() {}

  /**
   * Markers whose locations build the child's classpath: the analyzer itself and the libraries it
   * reads the class files with.
   */
  private static final Class<?>[] CHILD_CLASSPATH_MARKERS = {
    ClassUsageAnalyzer.class,
    org.objectweb.asm.ClassReader.class,
    org.apache.commons.io.IOUtils.class,
    org.slf4j.LoggerFactory.class
  };

  /**
   * Runs the analysis in a child JVM and returns its graph.
   *
   * @param mainClassDirectories the directories with the compiled main classes of the project
   * @param testClassDirectories the directories with the compiled test classes of the project
   * @param classpath the jars and class directories the project depends on
   * @param mainRoots classes known to be used by the main code although its bytecode does not
   *     reference them
   * @param testRoots the same, for the tests
   * @return the classes reachable from the project
   * @throws AnalysisFailureException if the child JVM cannot run, or fails
   */
  public static ClassUsageGraph analyzeForked(
      Collection<Path> mainClassDirectories,
      Collection<Path> testClassDirectories,
      Collection<File> classpath,
      Collection<String> mainRoots,
      Collection<String> testRoots)
      throws AnalysisFailureException {
    final Process process;
    try {
      process =
          new ProcessBuilder(
                  javaExecutable(), "-cp", childClasspath(), ForkedAnalysis.class.getName())
              .start();
    } catch (IOException e) {
      throw new AnalysisFailureException("Unable to start the forked analysis", e);
    }
    // The child reports on stderr while it works; read it alongside the graph so that neither
    // pipe can fill up and block the child.
    final StringBuilder childErrors = new StringBuilder();
    final Thread errorReader =
        new Thread(() -> {
          try (BufferedReader reader =
              new BufferedReader(
                  new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
              childErrors.append(line).append('\n');
            }
          } catch (IOException e) {
            // The child is gone; there is nothing left to report.
          }
        });
    errorReader.start();
    writeInput(
        process, mainClassDirectories, testClassDirectories, classpath, mainRoots, testRoots);
    final String graphText = readText(process);
    errorReader.interrupt();
    try {
      errorReader.join();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AnalysisFailureException("The forked analysis was interrupted", e);
    }
    final int exitCode;
    try {
      exitCode = process.waitFor();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AnalysisFailureException("The forked analysis was interrupted", e);
    }
    if (exitCode != 0) {
      throw new AnalysisFailureException(
          "The forked analysis failed with exit code " + exitCode + ":\n" + childErrors);
    }
    return readGraph(graphText);
  }

  /**
   * The child: reads the analysis input from its standard input, runs the analysis and writes the
   * graph to its standard output.
   *
   * @param args unused; the input arrives on standard input
   * @throws Exception whatever the analysis throws; the JVM reports it on stderr and exits non-zero
   */
  public static void main(String[] args) throws Exception {
    final List<Path> mainClassDirectories = new ArrayList<>();
    final List<Path> testClassDirectories = new ArrayList<>();
    final List<File> classpath = new ArrayList<>();
    final Set<String> mainRoots = new LinkedHashSet<>();
    final Set<String> testRoots = new LinkedHashSet<>();
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        final int separator = line.indexOf('\t');
        if (separator < 0) {
          throw new IllegalArgumentException("Malformed analysis input line: " + line);
        }
        final String key = line.substring(0, separator);
        final String value = line.substring(separator + 1);
        switch (key) {
          case "mainDir":
            mainClassDirectories.add(Paths.get(value));
            break;
          case "testDir":
            testClassDirectories.add(Paths.get(value));
            break;
          case "cp":
            classpath.add(new File(value));
            break;
          case "mainRoot":
            mainRoots.add(value);
            break;
          case "testRoot":
            testRoots.add(value);
            break;
          default:
            throw new IllegalArgumentException("Unknown analysis input key: " + key);
        }
      }
    }
    final ClassUsageGraph graph =
        new ClassUsageAnalyzer()
            .analyze(mainClassDirectories, testClassDirectories, classpath, mainRoots, testRoots);
    try (BufferedWriter writer =
        new BufferedWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8))) {
      writeGraph(writer, graph);
    }
  }

  private static String javaExecutable() {
    final String name =
        System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("windows")
            ? "java.exe"
            : "java";
    return Paths.get(System.getProperty("java.home"), "bin", name).toString();
  }

  /** The child's classpath: the jars and directories the marker classes were loaded from. */
  private static String childClasspath() throws AnalysisFailureException {
    final Set<Path> entries = new LinkedHashSet<>();
    for (Class<?> marker : CHILD_CLASSPATH_MARKERS) {
      final ProtectionDomain domain = marker.getProtectionDomain();
      if (domain == null || domain.getCodeSource() == null) {
        throw new AnalysisFailureException(
            "Cannot determine the classpath of " + marker.getName() + " to fork the analysis");
      }
      try {
        entries.add(Paths.get(domain.getCodeSource().getLocation().toURI()).toRealPath());
      } catch (Exception e) {
        throw new AnalysisFailureException(
            "Cannot determine the classpath of " + marker.getName() + " to fork the analysis", e);
      }
    }
    final List<String> classpath = new ArrayList<>();
    for (Path entry : entries) {
      classpath.add(entry.toString());
    }
    return String.join(File.pathSeparator, classpath);
  }

  /** Writes the analysis input to the child and closes its standard input. */
  private static void writeInput(
      Process process,
      Collection<Path> mainClassDirectories,
      Collection<Path> testClassDirectories,
      Collection<File> classpath,
      Collection<String> mainRoots,
      Collection<String> testRoots)
      throws AnalysisFailureException {
    try (BufferedWriter writer =
        new BufferedWriter(
            new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8))) {
      for (Path directory : mainClassDirectories) {
        writeLine(writer, "mainDir", directory.toString());
      }
      for (Path directory : testClassDirectories) {
        writeLine(writer, "testDir", directory.toString());
      }
      for (File entry : classpath) {
        writeLine(writer, "cp", entry.getPath());
      }
      for (String root : mainRoots) {
        writeLine(writer, "mainRoot", root);
      }
      for (String root : testRoots) {
        writeLine(writer, "testRoot", root);
      }
    } catch (IOException e) {
      throw new AnalysisFailureException("Unable to write the analysis input", e);
    }
  }

  private static void writeGraph(BufferedWriter writer, ClassUsageGraph graph) throws IOException {
    for (String className : graph.getProjectClasses()) {
      writeLine(writer, "P", className);
    }
    for (String className : graph.getMainEntryPoints()) {
      writeLine(writer, "M", className);
    }
    for (String className : graph.getEntryPoints()) {
      writeLine(writer, "E", className);
    }
    for (Map.Entry<String, Set<String>> usage : graph.getUsagesPerClass().entrySet()) {
      writeLine(writer, "U", usage.getKey(), usage.getValue());
    }
    for (Map.Entry<String, Set<String>> providers : graph.getServiceProviders().entrySet()) {
      writeLine(writer, "S", providers.getKey(), providers.getValue());
    }
  }

  /** Reads the graph the child wrote on its standard output. */
  private static String readText(Process process) throws AnalysisFailureException {
    final StringBuilder text = new StringBuilder();
    try (BufferedReader reader =
        new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        text.append(line).append('\n');
      }
    } catch (IOException e) {
      throw new AnalysisFailureException("Unable to read the result of the forked analysis", e);
    }
    return text.toString();
  }

  private static ClassUsageGraph readGraph(String text) throws AnalysisFailureException {
    final Set<String> projectClasses = new LinkedHashSet<>();
    final Set<String> mainEntryPoints = new LinkedHashSet<>();
    final Set<String> entryPoints = new LinkedHashSet<>();
    final Map<String, Set<String>> usagesPerClass = new LinkedHashMap<>();
    final Map<String, Set<String>> serviceProviders = new LinkedHashMap<>();
    for (String line : text.split("\n")) {
      if (line.isEmpty()) {
        continue;
      }
      final String[] parts = line.split("\t");
      switch (parts[0]) {
        case "P":
          projectClasses.add(parts[1]);
          break;
        case "M":
          mainEntryPoints.add(parts[1]);
          break;
        case "E":
          entryPoints.add(parts[1]);
          break;
        case "U":
          usagesPerClass.put(parts[1], classes(parts));
          break;
        case "S":
          serviceProviders.put(parts[1], classes(parts));
          break;
        default:
          throw new AnalysisFailureException("Unknown analysis output line: " + line);
      }
    }
    return new ClassUsageGraph(
        projectClasses, mainEntryPoints, entryPoints, usagesPerClass, serviceProviders);
  }

  private static Set<String> classes(String[] tabSeparated) {
    final Set<String> names = new LinkedHashSet<>();
    Collections.addAll(names, Arrays.copyOfRange(tabSeparated, 2, tabSeparated.length));
    return names;
  }

  private static void writeLine(BufferedWriter writer, String kind, String value)
      throws IOException {
    writer.write(kind);
    writer.write('\t');
    writer.write(value);
    writer.write('\n');
  }

  private static void writeLine(BufferedWriter writer, String kind, String key, Set<String> values)
      throws IOException {
    writer.write(kind);
    writer.write('\t');
    writer.write(key);
    for (String value : values) {
      writer.write('\t');
      writer.write(value);
    }
    writer.write('\n');
  }
}
