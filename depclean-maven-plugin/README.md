# DepClean Maven plugin

Find potentially unused dependencies in a Java project. DepClean reads your compiled classes and leaves your POM unchanged. Use Maven 3.9 with Java 8 or newer, or Maven 4 with Java 17 or newer.

## Run once

Run this command from the directory containing your POM. Compiling the tests first lets DepClean recognize libraries used only by tests.

```bash
mvn test-compile se.kth.castor:depclean-maven-plugin:2.4.1:depclean
```

The examples use the [Maven Central release](https://central.sonatype.com/artifact/se.kth.castor/depclean-maven-plugin). For unreleased features, [build from source](../README.md#installing-and-building-from-source) and use the installed snapshot version.

## Run during the build

Add this plugin to `<build><plugins>` in your POM. The goal runs in the `package` phase, so `mvn verify` includes the analysis.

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
  <configuration>
    <createResultJson>true</createResultJson>
    <createCallGraphCsv>true</createCallGraphCsv>
  </configuration>
</plugin>
```

For a multi-module build, use `mvn -pl :app -am verify` to build the module with artifact ID `app` and its reactor dependencies. The goal runs in each selected module where the execution is configured.

The [demo project](../.github/demo) declares Guava without using it. Watch how the analysis identifies it and how a failure policy affects the build.

![Maven demo](../.img/demo.gif)

## Configuration

Set [analysis options and failure policies](../README.md#optional-parameters) in the plugin configuration or pass them as Maven properties. All switches default to `false` and filters to empty sets.

To fail on unused direct dependencies in compile scope only, add the following entries inside `<configuration>`.

```xml
<failIfUnusedDirect>true</failIfUnusedDirect>
<ignoreScopes>provided,test,runtime,system,import</ignoreScopes>
```

For a single invocation, run

```bash
mvn test-compile se.kth.castor:depclean-maven-plugin:2.4.1:depclean \
  -DfailIfUnusedDirect=true -DignoreScopes=provided,test,runtime,system,import
```

## Review the results

- The example configuration writes [JSON](../README.md#the-json-result) and call graph edges to `target/depclean-results.json` and `target/depclean-callgraph.csv`. CSV output requires JSON.
- Set `createPomDebloated` to write `pom-debloated.xml` next to your POM. Review the diff and run `mvn -f pom-debloated.xml verify` in the module. Exercise runtime paths such as reflective loading before removing dependencies.
- Use `mvn dependency:tree -Dverbose` to investigate versions omitted by Maven conflict resolution.

## Maven Site report

The read-only `report` goal shows dependency usage, test-only dependencies and aggregators. It applies filters and JVM isolation, skips failure policies and never writes a proposed POM. It can reuse the analysis in `target/depclean-analysis.json`.

Run it directly to generate `target/reports/depclean.html`.

```bash
mvn se.kth.castor:depclean-maven-plugin:2.4.1:report
```

To include `target/site/depclean.html` in Project Reports, add this section to the POM and run `mvn site`. The report needs Doxia 2. On Maven 3.9, pin `maven-site-plugin` 3.20.0 or newer under `<build><pluginManagement><plugins>` to avoid conflicts with other reports.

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

The goal forks `test-compile`, so the project does not need to be built first. If `depclean:depclean` already ran in the same build (for example `mvn verify site`) with the same settings, its result is reused instead of running the analysis again, provided the POM, source imports, resources, processor declarations, compiled classes and resolved dependency contents still match. Recompiling identical inputs can reuse the result. Replacing a SNAPSHOT JAR with different contents invalidates it.
