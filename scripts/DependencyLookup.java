// Run with the core classes and their runtime dependencies on the classpath.
// This measures repeated graph lookups, excluding graph construction and artifact I/O.
import java.util.HashSet;
import java.util.Set;
import se.kth.depclean.core.model.Dependency;

class DependencyLookup {
  public static void main(String[] args) {
    int size = 10000;
    Set<Dependency> graph = new HashSet<>();
    Dependency[] queries = new Dependency[size];
    for (int i = 0; i < size; i++) {
      String id = "lib" + i;
      graph.add(new Dependency("example", id, "1", "compile", null));
      graph.add(new Dependency("example", id, "1", "test", null));
      queries[i] = new Dependency("example", id, "1", "test", null);
    }
    for (int trial = 0; trial < 8; trial++) {
      int hits = 0;
      long start = System.nanoTime();
      for (int round = 0; round < 100; round++) {
        for (Dependency dependency : queries) {
          if (graph.contains(dependency)) {
            hits++;
          }
        }
      }
      long elapsed = System.nanoTime() - start;
      if (hits != size * 100) {
        throw new AssertionError(hits);
      }
      System.out.printf("%d lookups in %.1f ms%n", hits, elapsed / 1e6);
    }
  }
}
