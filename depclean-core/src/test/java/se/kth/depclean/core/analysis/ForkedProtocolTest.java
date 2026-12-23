package se.kth.depclean.core.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;

class ForkedProtocolTest {
  @Test
  void acceptsBlankLinesAndDeduplicatesServiceProviders() throws Exception {
    var input =
        new BufferedReader(new StringReader("\nS\tapi.Service\timpl.One\timpl.One\timpl.Two\n"));
    var graph = ForkedAnalysis.readGraph(input);
    assertThat(graph.getServiceProviders().get("api.Service"))
        .containsExactly("impl.One", "impl.Two");
  }

  @Test
  void rejectsUnknownRecordsAfterValidOutput() {
    var input = new BufferedReader(new StringReader("P\tapp.Main\nX\tother\n"));
    assertThatThrownBy(() -> ForkedAnalysis.readGraph(input))
        .isInstanceOf(AnalysisFailureException.class)
        .hasMessageContaining("Unknown analysis output line");
  }

  @Test
  void reportsChildExitCodeAndDiagnosticInsteadOfReturningAnEmptyGraph() {
    assertThatThrownBy(() ->
            ForkedAnalysis.analyzeForked(
                List.of(), List.of(), List.of(), List.of(), List.of("app.Test\nmalformed")))
        .isInstanceOf(AnalysisFailureException.class)
        .hasMessageContaining("failed with exit code")
        .hasMessageContaining("Malformed analysis input line");
  }
}
