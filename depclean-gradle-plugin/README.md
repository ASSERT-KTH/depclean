# DepClean Gradle plugin

Use DepClean to see which libraries your Java project uses and which ones may be removable. It leaves your build files unchanged.

![Gradle demo](../.img/demo-gradle.gif)

The demo runs the plugin on a [small app](../.github/demo-gradle) and is re-recorded on every release.

### Prototype Stage

Build with JDK 21 or 25 from the repository root. The plugin targets Java 17. Gradle TestKit runs against the current checkout.

```bash
./mvnw -pl depclean-core -am clean install
cd depclean-gradle-plugin
./gradlew clean build publishToMavenLocal
```

In the consuming project's `settings.gradle`, put the local repository in the plugin resolution block.

```groovy
pluginManagement {
    repositories {
        mavenLocal()
        gradlePluginPortal()
    }
}
```

Apply the locally installed version in `build.gradle`.

```groovy
plugins {
    id 'java'
    id 'se.kth.castor.depclean-gradle-plugin' version '2.4.2-SNAPSHOT'
}

depclean {
    createResultJson = true
    createCallGraphCsv = true
    ignoreDependencies = ['org[.]example:driver:.*']
}
```

## Tasks

- `./gradlew debloat` analyzes dependencies and writes the requested files. With the example above, look in `build/` for `depclean-results.json` and `depclean-callgraph.csv`.
- `./gradlew depcleanReport` writes `build/reports/depclean.html`. Like Maven's `report` goal, it applies the analysis filters and `forkJvm` but ignores failure policies and other output options.

The root task includes subprojects that apply the plugin. Run a qualified task such as `./gradlew :app:debloat` for one subproject. Gradle tracks sources, resources, compiled classes, resolved classpaths and analysis settings for up-to-date checks.

## Reviewing a proposed dependency block

The generated file uses Groovy syntax. In a temporary checkout, replace the existing dependency
declarations with the proposal and run `./gradlew clean check`. Translate the block when using
Kotlin DSL. A classifier such as `group:library:1.0:extra` identifies a separate artifact.
Review variant attributes, platforms and capabilities manually. A dependency block cannot
reconstruct every rule in a build script.

If a selected classpath cannot be resolved, the task fails and names the configuration.
Fix repository access or the declaration first. Use `ignoreConfiguration` only when the
classpath should be excluded from the analysis.

## Configuration

All switches default to `false` and filters to empty sets. See the [shared Maven and Gradle options](../README.md#optional-parameters) for details.

| Gradle properties | Behavior |
| --- | --- |
| `skipDepClean`, `forkJvm` | Skip analysis or isolate it in a child JVM per project. |
| `ignoreDependencies`, `ignoreScopes`, `ignoreTests` | Apply coordinate patterns, ignore selected scopes or omit test usage. |
| `createResultJson`, `includeTypeLists`, `createCallGraphCsv` | Enable JSON, add class lists or emit the call graph alongside JSON. |
| `createBuildDebloated` | Write `debloated-dependencies.gradle` in the project directory. The proposal preserves declared configurations for known modules and uses `implementation` or `testImplementation` for promoted dependencies. Review exclusions, custom configurations and version catalogs before applying it. |
| `failIfUnusedDirect`, `failIfUnusedTransitive` | Fail on unused direct or transitive dependencies. |
| `failIfUnusedInheritedDirect`, `failIfUnusedInheritedTransitive` | Apply separate checks to inherited dependencies. A first-level module absent from declarable configurations counts as inherited. Gradle cannot distinguish a convention plugin's declarations from handwritten ones in the same configuration. |
| `ignoreConfiguration` | Exclude exact classpaths before resolution. The aliases `compile` and `testCompile` exclude both compile and runtime classpaths for the main or test source set. A dependency on another active classpath remains visible. |
| `project` | Override the project to analyze. By default the extension applies to its own project. |

Main classpaths map to the report scope `compile` and test classpaths to `testCompile`. The `ignoreScopes` value `test` also skips test roots. Use `ignoreConfiguration = ['testCompileClasspath', 'testRuntimeClasspath']` to omit both test classpaths from resolution.

Existing builds can keep `ignoreTest` (alias for `ignoreTests`), `ignoreDependency` (merged with `ignoreDependencies`) and `failIfUnusedInherited` (enables both inherited checks). With JSON enabled, `createClassUsageCsv` writes the standard call graph and the legacy `class-usage.csv` with a `Dependency` column.
