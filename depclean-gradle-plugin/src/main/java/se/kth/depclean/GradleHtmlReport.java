package se.kth.depclean;

import com.google.common.html.HtmlEscapers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import se.kth.depclean.core.analysis.model.ProjectDependencyAnalysis;
import se.kth.depclean.core.model.Dependency;

/** Standalone equivalent of the Maven Site report. */
final class GradleHtmlReport {
  private static final String NEXT_CELL = "</td><td>";

  static final String FILE = "reports/depclean.html";

  private GradleHtmlReport() {}

  static void write(Path build, String name, ProjectDependencyAnalysis analysis)
      throws IOException {
    Path output = build.resolve(FILE);
    Files.createDirectories(build.resolve("reports"));
    StringBuilder html =
        new StringBuilder(
            """
            <!doctype html><html lang="en"><meta charset="utf-8">
            <title>DepClean dependency analysis</title>
            <style>body{font:1rem system-ui;margin:2rem}table{border-collapse:collapse}
            th,td{text-align:left;vertical-align:top;padding:.5rem;border:1px solid #bbb}
            details{overflow-wrap:anywhere;max-width:50rem}</style>
            <h1>DepClean ·\
            """);
    html.append(escape(name)).append("</h1>");
    section(html, analysis, "Used direct", analysis.getUsedDirectDependencies());
    section(html, analysis, "Used transitive", analysis.getUsedTransitiveDependencies());
    section(html, analysis, "Used inherited direct", analysis.getUsedInheritedDirectDependencies());
    section(
        html,
        analysis,
        "Used inherited transitive",
        analysis.getUsedInheritedTransitiveDependencies());
    section(html, analysis, "Potentially unused direct", analysis.getUnusedDirectDependencies());
    section(
        html,
        analysis,
        "Potentially unused transitive",
        analysis.getUnusedTransitiveDependencies());
    section(
        html,
        analysis,
        "Potentially unused inherited direct",
        analysis.getUnusedInheritedDirectDependencies());
    section(
        html,
        analysis,
        "Potentially unused inherited transitive",
        analysis.getUnusedInheritedTransitiveDependencies());
    section(html, analysis, "Ignored", analysis.getIgnoredDependencies());
    section(html, analysis, "Used only by tests", analysis.getDependenciesUsedOnlyByTests());
    section(html, analysis, "Aggregators", analysis.getAggregators().keySet());
    Files.writeString(output, html.append("</html>"));
  }

  private static void section(
      StringBuilder html,
      ProjectDependencyAnalysis analysis,
      String title,
      Set<Dependency> dependencies) {
    html.append("<h2>").append(title).append(" (").append(dependencies.size()).append(")</h2>");
    if (dependencies.isEmpty()) {
      return;
    }
    html.append(
        "<table><tr><th>Coordinates and scope</th><th>Bytes</th><th>Used classes</th><th>Usage</th></tr>");
    for (Dependency dependency :
        dependencies.stream().sorted(Comparator.comparing(Dependency::artifactKey)).toList()) {
      html.append("<tr><td>")
          .append(
              escape(
                  dependency.getGroupId()
                      + ":"
                      + dependency.reportArtifactId()
                      + ":"
                      + dependency.getVersion()
                      + ":"
                      + dependency.getScope()))
          .append(NEXT_CELL)
          .append(dependency.getSize())
          .append(NEXT_CELL);
      var info = analysis.getDependencyInfo(dependency.artifactKey());
      if (info == null) {
        html.append("—</td><td>—</td></tr>");
        continue;
      }
      html.append(info.usedTypes().size())
          .append(" / ")
          .append(info.allTypes().size())
          .append(NEXT_CELL);
      var aggregator = info.aggregator();
      if (aggregator != null) {
        html.append(aggregator.getUsedDependencies())
            .append(" of ")
            .append(aggregator.getDependencies())
            .append(" dependencies used");
      }
      var usage = info.usage();
      if (usage != null) {
        if (usage.isIgnored()) html.append("Ignored by configuration");
        details(html, "Main classes", usage.getMainClasses());
        details(html, "Test classes", usage.getTestClasses());
        details(html, "Dependencies", usage.getDependencies());
        details(html, "Services", usage.getServices());
        details(html, "XML resources", usage.getXmlResourceClasses());
        details(html, "Imports", usage.getImportedClasses());
        details(html, "Annotation processors", usage.getAnnotationProcessors());
      }
      details(html, "Used types", info.usedTypes());
      html.append("</td></tr>");
    }
    html.append("</table>");
  }

  private static void details(StringBuilder html, String title, Set<String> values) {
    if (!values.isEmpty()) {
      html.append("<details><summary>")
          .append(title)
          .append("</summary>")
          .append(escape(String.join(", ", values)))
          .append("</details>");
    }
  }

  private static String escape(String text) {
    return HtmlEscapers.htmlEscaper().escape(text);
  }
}
