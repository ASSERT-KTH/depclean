# DepClean <img src=".img/logo.svg" align="left" height="135px" alt="DepClean logo"/>

[![build](https://github.com/ASSERT-KTH/depclean/actions/workflows/build.yml/badge.svg?branch=master&event=push)](https://github.com/ASSERT-KTH/depclean/actions/workflows/build.yml?query=branch%3Amaster+event%3Apush)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Maintainability Rating](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=sqale_rating)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Reliability Rating](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=reliability_rating)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Security Rating](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=security_rating)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Maven Central](https://img.shields.io/maven-central/v/se.kth.castor/depclean-core.svg)](https://search.maven.org/search?q=g:se.kth.castor%20AND%20a:depclean*)
[![Licence](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE.md)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=vulnerabilities)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Bugs](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=bugs)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Code Smells](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=code_smells)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Lines of Code](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=ncloc)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Duplicated Lines (%)](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=duplicated_lines_density)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![Technical Debt](https://sonarcloud.io/api/project_badges/measure?project=ASSERT-KTH_depclean&metric=sqale_index)](https://sonarcloud.io/summary/new_code?id=ASSERT-KTH_depclean)
[![codecov](https://codecov.io/gh/ASSERT-KTH/depclean/graph/badge.svg?token=X0XE6R72OD)](https://codecov.io/gh/ASSERT-KTH/depclean)

## Table of Contents

- [What is DepClean?](#what-is-depclean)
- [Usage](#usage)
- [Optional Parameters](#optional-parameters)
- [Maven Site report](#maven-site-report)
- [How does DepClean work?](#how-does-depclean-work)
- [Gradle Plugin](#gradle-plugin)
- [Installing and building from source](#installing-and-building-from-source)
- [Citation](#citation)
- [Contributing](#contributing)
- [License](#license)
- [Funding](#funding)

## What is DepClean?

**DepClean** analyzes Java dependencies in Maven and Gradle projects. It reports potentially unused dependencies, including transitive and inherited dependencies, and explains what uses each library.

Run the Maven `depclean` goal or the [Gradle `debloat` task](#gradle-plugin). Both can write a proposed build file or dependency block for review. Your original build files and sources stay unchanged.

### Main Features

* Trace compiled code, source imports, XML configuration and annotation processors.
* Recognize service providers registered in `META-INF/services` and `module-info`, and Spring Boot auto-configuration imports.
* Identify dependencies used only by tests and libraries that aggregate other dependencies.
* Generate HTML, JSON and call graph CSV reports.
* Fail builds selectively for unused direct, transitive or inherited dependencies.
* Run the analysis in a short-lived JVM per module.

For a visual overview of how DepClean works and what it can do for your project, check out the companion project: [**depclean-web**](https://github.com/ASSERT-KTH/depclean-web).

✨ **DepClean is the result of academic research** conducted at [KTH Royal Institute of Technology](https://www.kth.se/en) in Sweden. It was introduced in the paper:
["A Comprehensive Study of Bloated Dependencies in the Maven Ecosystem"](http://arxiv.org/pdf/2001.07808) ([DOI: 10.1007/s10664-020-09914-8](https://doi.org/10.1007/s10664-020-09914-8))

## Usage

DepClean requires Maven 3.9 or newer — including Maven 4, against which it is tested in CI (currently 4.0.0-rc-7) — and runs on any JVM from Java 8 upwards, regardless of the Java version your project targets. Note that Maven 4 itself needs Java 17 or newer.

Configure the `pom.xml` file of your Maven project to use DepClean as part of the build:

```xml
<plugin>
  <groupId>se.kth.castor</groupId>
  <artifactId>depclean-maven-plugin</artifactId>
  <version>2.4.1</version>
  <executions>
    <execution>
      <goals>
        <goal>depclean</goal>
      </goals>
    </execution>
  </executions>
</plugin>
```

Or you can run DepClean directly from the command line. It analyzes the compiled classes, so let Maven compile the project in the same call. `test-compile` is the earliest phase that also compiles the tests: DepClean checks test dependencies too, and after a plain `compile` a test-only dependency such as JUnit would be reported as unused.

```bash
cd {PATH_TO_MAVEN_PROJECT}
mvn test-compile se.kth.castor:depclean-maven-plugin:2.4.1:depclean
```

The examples above use the latest release published to [Maven Central](https://central.sonatype.com/artifact/se.kth.castor/depclean-maven-plugin). To try the latest snapshot instead, [build from source](#installing-and-building-from-source).

The demo below adds the plugin to the build of a [small app](.github/demo) that declares Jackson, Commons Lang and Guava but never uses Guava. On `mvn verify`, DepClean finds the unused dependency, writes a debloated POM and exports the analysis as JSON, and with `-DfailIfUnusedDirect=true` it fails the build. The demo is re-recorded from the current plugin on every release. See the [Gradle plugin](#gradle-plugin) for the Gradle version.

![Demo](.img/demo.gif)

## Optional Parameters

The Maven plugin can be configured with the following additional parameters. `ignoreDependencies`, `ignoreScopes`, `ignoreTests`, `skipDepClean` and `forkJvm` also apply to the [`report` goal](#maven-site-report).

Both plugins default to `false` for switches and empty sets for filters. Use these names as Maven configuration elements, Maven `-D` properties or Gradle `depclean` extension properties.

| Option | Effect |
| --- | --- |
| `skipDepClean` | Skip analysis and report generation. |
| `ignoreDependencies` | Treat matching dependencies as used. Each case-insensitive regular expression matches a full `group:name:version:scope` string, for example `org[.]example:driver:.*`. |
| `ignoreScopes` | Treat selected scopes as used. Maven accepts `compile`, `provided`, `test`, `runtime`, `system` and `import`. Gradle uses `compile` and `testCompile` and accepts `test` for test scope. |
| `ignoreTests` | Omit test roots and ignore test scope. A main dependency referenced only by tests can then appear unused. |
| `forkJvm` | Analyze each module in its own JVM to release memory when the child exits. |
| `createResultJson` | Write [depclean-results.json](#the-json-result) in the build directory (`target` for Maven, `build` for Gradle by default). |
| `includeTypeLists` | Include `allTypes` and `usedTypes` arrays in JSON. Leave disabled for smaller reports. |
| `createCallGraphCsv` | With JSON enabled, write `depclean-callgraph.csv` with columns `OriginClass,TargetClass,TargetDependency`. |
| `createPomDebloated` (Maven) or `createBuildDebloated` (Gradle) | Write `pom-debloated.xml` or `debloated-dependencies.gradle` in the project directory. |
| `failIfUnusedDirect` | Fail on unused direct dependencies. |
| `failIfUnusedTransitive` | Fail on unused transitive dependencies. |
| `failIfUnusedInheritedDirect` | Fail on unused direct dependencies inherited from a parent or convention. |
| `failIfUnusedInheritedTransitive` | Fail on unused transitive dependencies introduced by inherited dependencies. |

You can integrate DepClean in your CI/CD pipeline.
For example, if you want to fail the build in the presence of unused direct dependencies, while ignoring all the dependency scopes except the
`compile`, use the following plugin configuration.

```xml
<plugin>
  <groupId>se.kth.castor</groupId>
  <artifactId>depclean-maven-plugin</artifactId>
  <version>2.4.1</version>
  <executions>
    <execution>
      <goals>
        <goal>depclean</goal>
      </goals>
      <configuration>
        <failIfUnusedDirect>true</failIfUnusedDirect>
        <ignoreScopes>provided,test,runtime,system,import</ignoreScopes>
      </configuration>
    </execution>
  </executions>
</plugin>
```

Of course, it is also possible to execute DepClean with parameters directly from the command line. The previous example can be executed directly as follows:

```bash
mvn se.kth.castor:depclean-maven-plugin:2.4.1:depclean -DfailIfUnusedDirect=true -DignoreScopes=provided,test,runtime,system,import
```

### The JSON result

Each node of `depclean-results.json` describes a dependency: its coordinates, `scope`, `size`, `type` (`direct`, `transitive`, `inherited`), `status` (`used` or `bloated`), and its `children`. Besides these, a node has:

- The tree contains dependencies resolved for the build. It does not include omitted conflict losers; use `mvn dependency:tree -Dverbose` to inspect those.
- `typeCount`, `usedTypeCount` and `usageRatio`: how many classes the dependency has, and how many of them the project uses. With `includeTypeLists`, `allTypes` and `usedTypes` list them.
- `usedOnlyByTests`: true for a declared dependency with the `compile` or `runtime` scope that only the tests use. It can be declared with the `test` scope.
- `usage`, for a used dependency: why it is used. `mainClasses` and `testClasses` are the classes of the project that reference it, `dependencies` the other dependencies that reference it (how the project reaches it without referencing it itself), `services` the service types it provides an implementation of in `META-INF/services`, in its `module-info`, or as a Spring Boot auto-configuration, `xmlResources`, `imports` and `annotationProcessors` its classes found in XML resources, in the imports of the sources and in the annotation processors of the build. `ignored` is true when `ignoreDependencies` or `ignoreScopes` made it used.
- `aggregator`, for a dependency without classes of its own that brings others, such as a Spring Boot starter or `junit-jupiter`: how many of the dependencies with classes it brings (`dependencies`) are used (`usedDependencies`). An aggregator keeps its `status`, usually `bloated`, since its own bytecode cannot be used. The console output lists the declared aggregators in a section of their own.

Every `depclean` run also leaves a machine-readable summary of the analysis in `target/depclean-analysis.json`; the `report` goal reuses it to avoid analysing the project twice (and writes the file back whenever it has to analyse the project itself).

## Maven Site report

The `report` goal renders the analysis as a page of the Maven site (`target/site/depclean.html`), listed in the "Project Reports" section. It shows a summary per category (used and potentially unused × direct, transitive, inherited direct, inherited transitive, plus the dependencies excluded through `ignoreDependencies`), a table per category with coordinates, scope, size and notes, the dependencies only the tests use, the aggregators (dependencies without classes of their own, such as Spring Boot starters) with how much of what they bring is used, and, for each used dependency, why it is used and the classes the project uses from it. Note that dependencies removed through `ignoreScopes` (and the test-scope dependencies when `ignoreTests` is true) are counted as used, exactly as in the `depclean` goal. The report is read-only: it never writes `pom-debloated.xml` or fails the build.

```xml
<reporting>
  <plugins>
    <plugin>
      <groupId>se.kth.castor</groupId>
      <artifactId>depclean-maven-plugin</artifactId>
      <version>2.4.1</version>
      <reportSets>
        <reportSet>
          <reports>
            <report>report</report>
          </reports>
        </reportSet>
      </reportSets>
    </plugin>
  </plugins>
</reporting>
```

Then run `mvn site`. The goal forks `test-compile`, so the project does not need to be built first. If `depclean:depclean` already ran in the same build (for example `mvn verify site`) with the same settings, its result is reused instead of running the analysis again, as long as the POM, the compiled classes and the resolved dependency coordinates still match the fingerprint it stored. Recompiling identical sources does not invalidate it; neither does upgrading a dependency that is already resolved, only those whose coordinates change.

The report can also be generated on its own, in which case it is written to `target/reports/depclean.html`:

```bash
mvn se.kth.castor:depclean-maven-plugin:2.4.1:report
```

The report is built on Doxia 2 and therefore needs `maven-site-plugin` 3.20.0 or newer. Maven 3.9 still defaults to 3.12.1, so pin a recent version in `<build><pluginManagement>`; Maven 4 defaults to a compatible version. With an older site plugin the DepClean page itself can still appear, but its Doxia 2 classes clash with the plugin's Doxia and break sibling reports (for example `LinkageError: void org.apache.maven.doxia.sink.Sink.verbatim()`), so the pin matters.

## How does DepClean work?

By default, DepClean binds to the `package` phase of the Maven build lifecycle. It starts from the compiled classes of
the project under analysis and follows the references of the bytecode: to the classes of the dependencies they use, to
the classes those use, and so on. A dependency is used when at least one of its classes can be reached this way. The
class files of the dependencies are read straight from their jars, and only the ones the project can reach.

The bytecode does not tell everything, so DepClean also considers as used:

- the classes imported in the sources (the compiler inlines constants and erases source-retention annotations),
- the classes named in XML resources such as Spring XML configurations, `web.xml` or `persistence.xml`,
- the annotation processors configured for the `maven-processor-plugin`,
- the implementations registered in `META-INF/services` for a service type that the project can reach
  (the `ServiceLoader` mechanism), the implementations a modular jar declares in its `module-info`
  (`provides` clauses), and the JUnit Platform test engines when the project has tests.
- the Spring Boot auto-configurations that the jars list in their
  `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, when the
  project reaches the auto-configuration machinery (as `@SpringBootApplication` does): Spring Boot
  loads them at runtime, without any bytecode reference.

Whatever these classes reference is followed as well. Usages that only exist at runtime, such as reflection on a
computed class name, cannot be seen: this is why DepClean reports dependencies as *potentially* unused, and why
`ignoreDependencies` exists.

When a dependency declared with the `compile` or `runtime` scope is only reached from the tests, DepClean lists it
under "used only by the tests": it is not bloat, but it can be declared with the `test` scope.

With `createPomDebloated` enabled, the Maven plugin writes `pom-debloated.xml` in the project directory. It proposes these changes.

1. add all used transitive dependencies as direct dependencies
2. remove all unused direct dependencies
3. exclude all unused transitive dependencies

A dependency whose version the project's dependency management — a parent POM or an imported BOM — already resolves at its resolved version is added without a `<version>`: the debloated pom keeps following the management when it is upgraded, instead of pinning the versions it resolved to when the file was generated.

Review the proposed changes and test runtime paths that static analysis cannot see, especially reflective loading.

## Gradle Plugin

Build the plugin locally and apply it to your Java project using the [Gradle setup and configuration guide](depclean-gradle-plugin/README.md). Run `./gradlew debloat` for analysis or `./gradlew depcleanReport` for a read-only HTML report in `build/reports/depclean.html`. The plugin requires Java 17 or newer.

Gradle also accepts `ignoreConfiguration` for filtering classpaths and `project` for selecting the target project. The guide lists legacy aliases and the mapping between classpaths and report scopes.

![Gradle demo](.img/demo-gradle.gif)

## Installing and building from source

Prerequisites:

- [Java OpenJDK 21](https://openjdk.java.net) or above to build (the Maven plugin itself targets Java 8 bytecode and runs on Java 8+)
- No Maven installation needed — the Maven wrapper is included

In a terminal clone the repository and switch to the cloned folder:

```bash
git clone https://github.com/ASSERT-KTH/depclean.git
cd depclean
```

Then run the following command to build the application and install the plugin locally:

```bash
./mvnw clean install
```

## Citation

If you use DepClean in academic work, please cite the original paper (see also [CITATION.cff](CITATION.cff)):

```bibtex
@article{SotoValero2021,
  title     = {A comprehensive study of bloated dependencies in the {Maven} ecosystem},
  author    = {Soto-Valero, C{\'e}sar and Harrand, Nicolas and Monperrus, Martin and Baudry, Benoit},
  journal   = {Empirical Software Engineering},
  volume    = {26},
  number    = {3},
  pages     = {1--44},
  year      = {2021},
  doi       = {10.1007/s10664-020-09914-8}
}
```

## Contributing

Contributions are welcome! See the [contributing guidelines](CONTRIBUTING.md) for how to build the project and submit a pull request. Feel free to open an [issue](https://github.com/ASSERT-KTH/depclean/issues) for bug reports or feature suggestions — for security vulnerabilities, please follow the [security policy](SECURITY.md) instead. The [Gradle plugin](depclean-gradle-plugin/README.md) in particular is actively looking for contributors.

## License

Distributed under the MIT License. See [LICENSE](LICENSE.md) for more information.

## Funding

DepClean is partially funded by the [Wallenberg Autonomous Systems and Software Program (WASP)](https://wasp-sweden.org).

<img src=".img/wasp.svg" height="50px" alt="Wallenberg Autonomous Systems and Software Program (WASP)"/>
