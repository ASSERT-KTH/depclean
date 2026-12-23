package se.kth.depclean.core.report;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.Writer;
import se.kth.depclean.core.analysis.model.AggregatorUsage;
import se.kth.depclean.core.analysis.model.DependencyAnalysisInfo;
import se.kth.depclean.core.analysis.model.DependencyUsage;

/** Shared fields and escaping rules for Maven and Gradle dependency reports. */
public final class DependencyReportWriter {
  private DependencyReportWriter() {}

  /** Emits analysis fields inside the current dependency object. */
  public static void writeAnalysis(
      JsonWriter json, DependencyAnalysisInfo info, boolean includeTypeLists) throws IOException {
    json.name("typeCount")
        .value(info.allTypes().size())
        .name("usedTypeCount")
        .value(info.usedTypes().size())
        .name("usageRatio")
        .value(
            info.allTypes().isEmpty()
                ? 0.0
                : (double) info.usedTypes().size() / info.allTypes().size());
    if (includeTypeLists) {
      writeStrings(json, "allTypes", info.allTypes());
      writeStrings(json, "usedTypes", info.usedTypes());
    }
    json.name("usedOnlyByTests").value(info.usedOnlyByTests());
    DependencyUsage usage = info.usage();
    if (usage != null) {
      writeUsage(json, usage);
    }
    AggregatorUsage aggregator = info.aggregator();
    if (aggregator != null) {
      json.name("aggregator")
          .beginObject()
          .name("dependencies")
          .value(aggregator.getDependencies())
          .name("usedDependencies")
          .value(aggregator.getUsedDependencies())
          .endObject();
    }
  }

  /** Why a dependency is used; see {@link DependencyUsage} for the meaning of each list. */
  private static void writeUsage(JsonWriter json, DependencyUsage usage) throws IOException {
    json.name("usage").beginObject();
    writeStrings(json, "mainClasses", usage.getMainClasses());
    writeStrings(json, "testClasses", usage.getTestClasses());
    writeStrings(json, "dependencies", usage.getDependencies());
    writeStrings(json, "services", usage.getServices());
    writeStrings(json, "xmlResources", usage.getXmlResourceClasses());
    writeStrings(json, "imports", usage.getImportedClasses());
    writeStrings(json, "annotationProcessors", usage.getAnnotationProcessors());
    json.name("ignored").value(usage.isIgnored());
    json.endObject();
  }

  private static void writeStrings(JsonWriter json, String name, Iterable<String> values)
      throws IOException {
    json.name(name).beginArray();
    for (String value : values) {
      json.value(value);
    }
    json.endArray();
  }

  /** Writes a single CSV record, quoting fields containing commas, line breaks or quotes. */
  public static void writeEdge(Writer writer, String origin, String target, String dependency)
      throws IOException {
    writer.write(field(origin) + "," + field(target) + "," + field(dependency) + "\n");
  }

  private static String field(String value) {
    if (value.indexOf(',') < 0
        && value.indexOf('"') < 0
        && value.indexOf('\r') < 0
        && value.indexOf('\n') < 0) {
      return value;
    }
    return "\"" + value.replace("\"", "\"\"") + "\"";
  }
}
