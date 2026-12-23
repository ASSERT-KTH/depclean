package se.kth.depclean.core.analysis.model;

import java.util.Set;
import se.kth.depclean.core.model.Dependency;

/** A dependency with proposed exclusions. Exclusions do not change its coordinate identity. */
@SuppressWarnings("java:S2160") // Equality must stay symmetric with the original Dependency.
public class DebloatedDependency extends Dependency {

  private final Set<Dependency> exclusions;

  public DebloatedDependency(Dependency dependency, Set<Dependency> exclusions) {
    super(dependency);
    this.exclusions = exclusions;
  }

  public Set<Dependency> getExclusions() {
    return exclusions;
  }
}
