package se.kth.depclean.core.model;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Represents a dependency scope. */
@SuppressWarnings("java:S6206") // records are Java 16+, this module is built with --release 8
public final class Scope {

  private final String value;

  public Scope(String value) {
    this.value = value;
  }

  public String value() {
    return value;
  }

  @Override
  public boolean equals(@Nullable Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof Scope)) {
      return false;
    }
    Scope scope = (Scope) o;
    return Objects.equals(value, scope.value);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(value);
  }

  @Override
  public String toString() {
    return "Scope[value=" + value + "]";
  }
}
