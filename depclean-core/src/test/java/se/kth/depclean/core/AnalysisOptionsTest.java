package se.kth.depclean.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AnalysisOptionsTest {
  @Test
  void optionsSnapshotFiltersAndKeepIndependentFailurePolicies() {
    Set<String> scopes = new HashSet<>(Set.of("test"));
    AnalysisOptions.Builder builder =
        AnalysisOptions.builder().ignoreScopes(scopes).failIfUnusedInheritedDirect(true);
    AnalysisOptions first = builder.build();
    scopes.clear();
    AnalysisOptions second = builder.failIfUnusedInheritedTransitive(true).build();
    assertThat(first.ignoreScopes).containsExactly("test");
    assertThat(first.failIfUnusedInheritedDirect).isTrue();
    assertThat(first.failIfUnusedInheritedTransitive).isFalse();
    assertThat(second.ignoreScopes).isEmpty();
    assertThat(second.failIfUnusedInheritedTransitive).isTrue();
  }
}
