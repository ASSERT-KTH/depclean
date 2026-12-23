package se.kth.depclean.core.analysis;

import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import se.kth.depclean.core.model.ClassName;

/** Classes provided by a dependency and the subset used by the project. */
@SuppressWarnings("java:S6206") // Records require Java 16 and this module targets Java 8.
public final class DependencyTypes {

  private final Set<ClassName> allTypes;

  private final Set<ClassName> usedTypes;

  public DependencyTypes(Set<ClassName> allTypes, Set<ClassName> usedTypes) {
    this.allTypes = allTypes;
    this.usedTypes = usedTypes;
  }

  public Set<ClassName> getAllTypes() {
    return allTypes;
  }

  public Set<ClassName> getUsedTypes() {
    return usedTypes;
  }

  @Override
  public boolean equals(@Nullable Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DependencyTypes)) {
      return false;
    }
    DependencyTypes that = (DependencyTypes) o;
    return Objects.equals(allTypes, that.allTypes) && Objects.equals(usedTypes, that.usedTypes);
  }

  @Override
  public int hashCode() {
    return Objects.hash(allTypes, usedTypes);
  }
}
