package se.kth.depclean.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import se.kth.depclean.core.analysis.model.AggregatorUsage;
import se.kth.depclean.core.analysis.model.DependencyAnalysisInfo;
import se.kth.depclean.core.analysis.model.DependencyUsage;

class DependencyReportWriterTest {
  @Test
  void quotesCsvFieldsAndEscapesEmbeddedQuotes() throws IOException {
    StringWriter output = new StringWriter();
    DependencyReportWriter.writeEdge(output, "A", "B\nC", "a,\"c\"");
    assertThat(output.toString()).isEqualTo("A,\"B\nC\",\"a,\"\"c\"\"\"\n");
  }

  @Test
  void compactReportOmitsTypeListsAndAbsentUsage() throws IOException {
    var info =
        new DependencyAnalysisInfo(
            "unused",
            "direct",
            0L,
            new TreeSet<>(),
            new TreeSet<>(),
            null,
            new AggregatorUsage(3, 1),
            false);
    JsonObject result = report(info, false);
    assertThat(result.get("usageRatio").getAsDouble()).isZero();
    assertThat(result.keySet()).doesNotContain("allTypes", "usedTypes", "usage");
    assertThat(result.getAsJsonObject("aggregator").get("dependencies").getAsInt()).isEqualTo(3);
    assertThat(result.getAsJsonObject("aggregator").get("usedDependencies").getAsInt()).isOne();
  }

  @Test
  void detailedReportSeparatesEvidenceAndSortsTypes() throws IOException {
    var usage =
        DependencyUsage.builder()
            .testClass("Test")
            .service("Provider")
            .xmlResourceClass("Bean")
            .annotationProcessor("Processor")
            .ignored()
            .build();
    var info =
        new DependencyAnalysisInfo(
            "used",
            "direct",
            100L,
            new TreeSet<>(Set.of("Z", "A")),
            new TreeSet<>(Set.of("A")),
            usage,
            null,
            true);
    JsonObject result = report(info, true);
    assertThat(result.get("usageRatio").getAsDouble()).isEqualTo(0.5);
    assertThat(result.get("usedOnlyByTests").getAsBoolean()).isTrue();
    assertThat(result.getAsJsonArray("allTypes").get(0).getAsString()).isEqualTo("A");
    assertThat(result.has("aggregator")).isFalse();
    JsonObject evidence = result.getAsJsonObject("usage");
    assertThat(evidence.get("ignored").getAsBoolean()).isTrue();
    assertThat(evidence.getAsJsonArray("testClasses").get(0).getAsString()).isEqualTo("Test");
    assertThat(evidence.getAsJsonArray("services").get(0).getAsString()).isEqualTo("Provider");
    assertThat(evidence.getAsJsonArray("xmlResources").get(0).getAsString()).isEqualTo("Bean");
    assertThat(evidence.getAsJsonArray("annotationProcessors").get(0).getAsString())
        .isEqualTo("Processor");
  }

  private JsonObject report(DependencyAnalysisInfo info, boolean detailed) throws IOException {
    StringWriter output = new StringWriter();
    try (JsonWriter writer = new JsonWriter(output)) {
      writer.beginObject();
      DependencyReportWriter.writeAnalysis(writer, info, detailed);
      writer.endObject();
    }
    return JsonParser.parseString(output.toString()).getAsJsonObject();
  }
}
