package se.kth.depclean.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

class DependencyReportWriterTest {
  @Test
  void quotesCsvFieldsAndEscapesEmbeddedQuotes() throws IOException {
    StringWriter output = new StringWriter();
    DependencyReportWriter.writeEdge(output, "A", "B\nC", "a,\"c\"");
    assertThat(output.toString()).isEqualTo("A,\"B\nC\",\"a,\"\"c\"\"\"\n");
  }
}
