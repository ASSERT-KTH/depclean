package se.kth.depclean.core;

import com.google.common.collect.ImmutableSet;
import java.util.Set;

/** Immutable settings shared by the Maven and Gradle adapters. */
public final class AnalysisOptions {
  final boolean skipDepClean;
  final boolean ignoreTests;
  final Set<String> ignoreScopes;
  final Set<String> ignoreDependencies;
  final boolean failIfUnusedDirect;
  final boolean failIfUnusedTransitive;
  final boolean failIfUnusedInheritedDirect;
  final boolean failIfUnusedInheritedTransitive;
  final boolean createPomDebloated;
  final boolean createResultJson;
  final boolean createCallGraphCsv;
  final boolean includeTypeLists;
  final boolean forkJvm;

  private AnalysisOptions(Builder builder) {
    skipDepClean = builder.skipDepClean;
    ignoreTests = builder.ignoreTests;
    ignoreScopes = ImmutableSet.copyOf(builder.ignoreScopes);
    ignoreDependencies = ImmutableSet.copyOf(builder.ignoreDependencies);
    failIfUnusedDirect = builder.failIfUnusedDirect;
    failIfUnusedTransitive = builder.failIfUnusedTransitive;
    failIfUnusedInheritedDirect = builder.failIfUnusedInheritedDirect;
    failIfUnusedInheritedTransitive = builder.failIfUnusedInheritedTransitive;
    createPomDebloated = builder.createPomDebloated;
    createResultJson = builder.createResultJson;
    createCallGraphCsv = builder.createCallGraphCsv;
    includeTypeLists = builder.includeTypeLists;
    forkJvm = builder.forkJvm;
  }

  /** Starts with no filters, reports or failure conditions. */
  public static Builder builder() {
    return new Builder();
  }

  /** Collects options for one analysis. */
  public static final class Builder {
    private Builder() {}

    private boolean skipDepClean;
    private boolean ignoreTests;
    private Set<String> ignoreScopes = ImmutableSet.of();
    private Set<String> ignoreDependencies = ImmutableSet.of();
    private boolean failIfUnusedDirect;
    private boolean failIfUnusedTransitive;
    private boolean failIfUnusedInheritedDirect;
    private boolean failIfUnusedInheritedTransitive;
    private boolean createPomDebloated;
    private boolean createResultJson;
    private boolean createCallGraphCsv;
    private boolean includeTypeLists;
    private boolean forkJvm;

    /** Sets {@code skipDepClean} for this analysis. */
    public Builder skipDepClean(boolean value) {
      this.skipDepClean = value;
      return this;
    }

    /** Sets {@code ignoreTests} for this analysis. */
    public Builder ignoreTests(boolean value) {
      this.ignoreTests = value;
      return this;
    }

    /** Sets {@code ignoreScopes} for this analysis. */
    public Builder ignoreScopes(Set<String> value) {
      this.ignoreScopes = value;
      return this;
    }

    /** Sets {@code ignoreDependencies} for this analysis. */
    public Builder ignoreDependencies(Set<String> value) {
      this.ignoreDependencies = value;
      return this;
    }

    /** Sets {@code failIfUnusedDirect} for this analysis. */
    public Builder failIfUnusedDirect(boolean value) {
      this.failIfUnusedDirect = value;
      return this;
    }

    /** Sets {@code failIfUnusedTransitive} for this analysis. */
    public Builder failIfUnusedTransitive(boolean value) {
      this.failIfUnusedTransitive = value;
      return this;
    }

    /** Sets {@code failIfUnusedInheritedDirect} for this analysis. */
    public Builder failIfUnusedInheritedDirect(boolean value) {
      this.failIfUnusedInheritedDirect = value;
      return this;
    }

    /** Sets {@code failIfUnusedInheritedTransitive} for this analysis. */
    public Builder failIfUnusedInheritedTransitive(boolean value) {
      this.failIfUnusedInheritedTransitive = value;
      return this;
    }

    /** Sets {@code createPomDebloated} for this analysis. */
    public Builder createPomDebloated(boolean value) {
      this.createPomDebloated = value;
      return this;
    }

    /** Sets {@code createResultJson} for this analysis. */
    public Builder createResultJson(boolean value) {
      this.createResultJson = value;
      return this;
    }

    /** Sets {@code createCallGraphCsv} for this analysis. */
    public Builder createCallGraphCsv(boolean value) {
      this.createCallGraphCsv = value;
      return this;
    }

    /** Sets {@code includeTypeLists} for this analysis. */
    public Builder includeTypeLists(boolean value) {
      this.includeTypeLists = value;
      return this;
    }

    /** Sets {@code forkJvm} for this analysis. */
    public Builder forkJvm(boolean value) {
      this.forkJvm = value;
      return this;
    }

    /** Takes a defensive copy of both filters. */
    public AnalysisOptions build() {
      return new AnalysisOptions(this);
    }
  }
}
