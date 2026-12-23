package se.kth.depclean

import se.kth.depclean.core.model.Dependency
import se.kth.depclean.core.analysis.model.DebloatedDependency
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.apache.commons.io.FileUtils
import groovy.json.JsonSlurper
import spock.lang.Specification

import static org.gradle.testkit.runner.TaskOutcome.SUCCESS
import static org.gradle.testkit.runner.TaskOutcome.UP_TO_DATE

class DepCleanGradleFT extends Specification {

    File emptyProjectFile = new File("src/test/resources-fts/empty_project")

    def "Test that the DepClean gradle plugin runs on an empty project"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(emptyProjectFile).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        // No compiled classes exist: debloat must succeed gracefully instead of
        // crashing with "build/classes does not exist" (issue #218)
        BuildResult debloatResult = createRunner(emptyProjectFile, "debloat")

        then:
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())
        if (Boolean.getBoolean("depclean.configurationCacheTest")) {
            BuildResult secondRun = createRunner(emptyProjectFile, "debloat")
            assert secondRun.output.contains("Reusing configuration cache")
        }
    }

    String projectPath1 = "src/test/resources-fts/all_dependencies_unused"
    File allDependenciesUnused = new File(projectPath1)
    File originalOutputFile1 = new File(projectPath1 + "/originalOutputFile.txt")
    File expectedOutputFile1 = new File(projectPath1 + "/expectedOutputFile.txt")

    def "Test that depclean gradle plugin runs on a project which has only unused dependencies"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(allDependenciesUnused).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        BuildResult buildResult = createRunner(allDependenciesUnused, "build")
        BuildResult debloatResult = createRunner(allDependenciesUnused, "debloat")

        then:
        assert checkTaskOutcome(buildResult.task(":build").getOutcome())
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())

        originalOutputFile1.write(debloatResult.getOutput())
        assert compareOutputs(expectedOutputFile1, originalOutputFile1)
        FileUtils.forceDelete(new File(projectPath1 + "/build"))
    }

    String projectPath2 = "src/test/resources-fts/all_dependencies_used"
    File allDependenciesUsed = new File(projectPath2)
    File originalOutputFile2 = new File(projectPath2 + "/originalOutputFile.txt")
    File expectedOutputFile2 = new File(projectPath2 + "/expectedOutputFile.txt")

    def "Test that depclean gradle plugin runs on a project which has only used dependencies"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(allDependenciesUsed).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        BuildResult buildResult = createRunner(allDependenciesUsed, "build")
        BuildResult debloatResult = createRunner(allDependenciesUsed, "debloat")

        then:
        assert checkTaskOutcome(buildResult.task(":build").getOutcome())
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())

        originalOutputFile2.write(debloatResult.getOutput())
        assert compareOutputs(expectedOutputFile2, originalOutputFile2)
        FileUtils.forceDelete(new File(projectPath2 + "/build"))
    }

    String projectPath3 = "src/test/resources-fts/debloated_dependencies.gradle_is_correct"
    File debloatedDependenciesIsCorrect = new File(projectPath3)
    File generatedDebloatedDependenciesDotGradle = new File(projectPath3 + "/debloated-dependencies.gradle");

    def "Test that the DepClean creates a proper debloated-dependencies.gradle file"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(debloatedDependenciesIsCorrect).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        BuildResult buildResult = createRunner(debloatedDependenciesIsCorrect, "build")
        BuildResult debloatResult = createRunner(debloatedDependenciesIsCorrect, "debloat")

        then:
        assert checkTaskOutcome(buildResult.task(":build").getOutcome())
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())

        assert generatedDebloatedDependenciesDotGradle.text.contains("implementation('com.fasterxml.jackson.core:jackson-core:2.22.4')")
        assert !generatedDebloatedDependenciesDotGradle.text.contains('jackson-databind')
        assert !generatedDebloatedDependenciesDotGradle.text.contains('mapstruct')
        FileUtils.forceDelete(new File(projectPath3 + "/build"))
    }

    String projectPath4 = "src/test/resources-fts/json_should_be_correct"
    File json_should_be_correct = new File(projectPath4)
    File generatedResultDotJson = new File(projectPath4 + "/build/depclean-results.json");
    File generatedClassUsageCsv = new File(projectPath4 + "/build/class-usage.csv");

    def "Test that the depclean creates a proper results.json file"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(json_should_be_correct).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        BuildResult buildResult = createRunner(json_should_be_correct, "testClasses")
        BuildResult debloatResult = createRunner(json_should_be_correct, "debloat")

        then:
        assert checkTaskOutcome(buildResult.task(":testClasses").getOutcome())
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())

        assert generatedResultDotJson.exists()

        and: "the Gradle report uses the shared depclean JSON node format"
        def report = new JsonSlurper().parse(generatedResultDotJson)
        assert report.children.every { it.containsKey("typeCount") && it.containsKey("usedTypeCount") }
        assert report.children.every { !it.containsKey("omitted") }
        assert report.children.find { it.artifactId == "commons-codec" }.usage.mainClasses == ["org.UseCommonsCodec"]

        def testOnly = report.children.find { it.artifactId == "commons-io" }
        assert testOnly.usedOnlyByTests
        assert testOnly.usage.testClasses == ["org.TargetDependencyExample"]
        assert testOnly.usedTypes.contains("org.apache.commons.io.FileUtils")
        assert testOnly.allTypes.size() == testOnly.typeCount

        and: "the class-usage CSV lists each edge once, under the dependency owning its target"
        List<String> lines = generatedClassUsageCsv.readLines()
        assert lines[0] == "OriginClass,TargetClass,Dependency"
        List<String> edges = lines.drop(1)
        assert edges.any { it.contains("TargetDependencyExample,org.apache.commons.io.FileUtils,") }
        def canonicalEdges = new File(json_should_be_correct, "build/depclean-callgraph.csv").readLines()
        assert canonicalEdges.first() == "OriginClass,TargetClass,TargetDependency"
        assert canonicalEdges.drop(1).any { it.endsWith("," + testOnly.id) }
        assert report.id == "org.foo.bar:foobar:jar:1.0.0-SNAPSHOT:null"
        assert report.children.every { it.parent == "org.foo.bar:foobar:jar:1.0.0-SNAPSHOT" }
        assert report.allTypes == [] && report.usedTypes == []
        assert edges.every { it.split(",").length == 3 }
        assert edges.size() == edges.toSet().size()
        // JDK classes belong to no dependency, so they never appear as targets
        assert edges.every { !it.split(",")[1].startsWith("java.") }
        // the project's own class references commons-codec, which must be attributed to it
        // (the origin may or may not carry its package prefix, see ClassFileVisitorUtils.getChild)
        assert edges.any { it ==~ /(org\.)?UseCommonsCodec,org\.apache\.commons\.codec\.Charsets,commons-codec:commons-codec:1\.23\.0/ }
    }

    String projectPath5 = "src/test/resources-fts/multi_project"
    File multiProject = new File(projectPath5)

    def "Test that the analysis of a project does not leak into the next one"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(multiProject).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        BuildResult buildResult = createRunner(multiProject, "build")
        // Only the root task, which analyzes the root project and then its subprojects, so that the
        // assertions below cannot be satisfied by the report of the subproject's own task.
        BuildResult debloatResult = createRunner(multiProject, ":debloat")

        then:
        assert checkTaskOutcome(buildResult.task(":build").getOutcome())
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())

        // The root project uses jackson-databind, the subproject only declares it. The subproject
        // is analyzed after the root project by the same task action, so without resetting the
        // shared call graph the classes used by the root project are still reachable and
        // jackson-databind is wrongly reported as used for the subproject.
        String output = debloatResult.getOutput()
        String subprojectReport = output.substring(output.indexOf("Analyzing subproject:"))
        assert subprojectReport.contains("POTENTIALLY UNUSED DIRECT DEPENDENCIES [1]")
        assert subprojectReport.contains("com.fasterxml.jackson.core:jackson-databind:2.22.4")

        cleanup:
        FileUtils.forceDelete(new File(projectPath5 + "/build"))
        FileUtils.forceDelete(new File(projectPath5 + "/unused-subproject/build"))
        FileUtils.forceDelete(new File(projectPath5 + "/.gradle"))
        FileUtils.forceDelete(new File(projectPath5 + "/userHome"))
    }

    String projectPath6 = "src/test/resources-fts/xml_config_classes_used"
    File xmlConfigClassesUsed = new File(projectPath6)
    File originalOutputFile6 = new File(projectPath6 + "/originalOutputFile.txt")
    File expectedOutputFile6 = new File(projectPath6 + "/expectedOutputFile.txt")

    def "Test that a dependency only referenced in a Spring XML configuration is considered used"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(xmlConfigClassesUsed).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        BuildResult buildResult = createRunner(xmlConfigClassesUsed, "build")
        BuildResult debloatResult = createRunner(xmlConfigClassesUsed, "debloat")

        then:
        assert checkTaskOutcome(buildResult.task(":build").getOutcome())
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())

        originalOutputFile6.write(debloatResult.getOutput())
        assert compareOutputs(expectedOutputFile6, originalOutputFile6)
        FileUtils.forceDelete(new File(projectPath6 + "/build"))
    }

    String projectPath7 = "src/test/resources-fts/ignored_dependency_excludes_transitives"
    File ignoredDependencyExcludesTransitives = new File(projectPath7)
    File originalOutputFile7 = new File(projectPath7 + "/originalOutputFile.txt")
    File expectedOutputFile7 = new File(projectPath7 + "/expectedOutputFile.txt")

    def "Test that ignoring a direct dependency also ignores the dependencies it induces"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(ignoredDependencyExcludesTransitives).build()

        when:
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        BuildResult buildResult = createRunner(ignoredDependencyExcludesTransitives, "build")
        BuildResult debloatResult = createRunner(ignoredDependencyExcludesTransitives, "debloat")

        then:
        assert checkTaskOutcome(buildResult.task(":build").getOutcome())
        assert checkTaskOutcome(debloatResult.task(":debloat").getOutcome())

        originalOutputFile7.write(debloatResult.getOutput())
        assert compareOutputs(expectedOutputFile7, originalOutputFile7)
        FileUtils.forceDelete(new File(projectPath7 + "/build"))
    }

    def "read-only report escapes project names and ignores failure and write options"() {
        given:
        File dir = java.nio.file.Files.createTempDirectory("depclean-report").toFile()
        new File(dir, "settings.gradle").text = "rootProject.name = 'a&b'"
        new File(dir, "build.gradle").text = """
            plugins {
                id 'java'
                id 'se.kth.castor.depclean-gradle-plugin'
            }
            repositories { mavenCentral() }
            dependencies { implementation 'commons-io:commons-io:2.22.0' }
            depclean {
                failIfUnusedDirect = true
                createResultJson = true
                createBuildDebloated = true
            }
        """

        when:
        createRunner(dir, "depcleanReport")
        def html = new File(dir, "build/reports/depclean.html").getText("UTF-8")

        then:
        html.contains("a&amp;b")
        html.contains("Potentially unused direct (1)")
        html.contains("commons-io:commons-io:2.22.0:compile")
        !new File(dir, "build/depclean-results.json").exists()
        !new File(dir, "debloated-dependencies.gradle").exists()

        when: 'the analysis task honors the same build failure policy'
        def failed = GradleRunner.create()
                .withProjectDir(dir)
                .withPluginClasspath()
                .withArguments("debloat")
                .withDebug(true)
                .buildAndFail()

        then:
        failed.task(":debloat").outcome == TaskOutcome.FAILED
        failed.output.contains("Build failed due to unused direct dependencies")
        !new File(dir, "build/depclean-results.json").exists()

        cleanup:
        dir.deleteDir()
    }

    def "keeps distinct compile and runtime declarations for the same module"() {
        given:
        def used = new DebloatedDependency(new Dependency("example", "lib", "1", "compile", null), [] as Set)
        def names = ["compileOnly", "runtimeOnly"] as Set

        expect:
        GradleDependencyManager.dependenciesBlock([used] as Set, ["example:lib": names]).readLines() ==
            ["dependencies {", "    compileOnly('example:lib:1')", "    runtimeOnly('example:lib:1')", "}"]
    }

    def "unresolved dependencies fail analysis instead of producing a partial report"() {
        given:
        def project = ProjectBuilder.builder().build()
        project.plugins.apply("java")
        project.dependencies.add("implementation", "example:unavailable:1")

        when:
        new GradleDependencyManager(project, [project.configurations.compileClasspath] as Set)

        then:
        def failure = thrown(org.gradle.api.GradleException)
        failure.message.contains("compileClasspath")
    }

    def "generated Gradle dependencies exclude unused children in stable order"() {
        given:
        def root = new Dependency("example", "lib", "1", "testCompile", null)
        def children = ["z", "a"].collect { new Dependency("example", it, "1", "compile", null) }
        def used = new DebloatedDependency(root, children as Set)

        expect:
        GradleDependencyManager.dependenciesBlock([used] as Set, [:]) == """dependencies {
    testImplementation('example:lib:1') {
        exclude group: 'example', module: 'a'
        exclude group: 'example', module: 'z'
    }
}
"""
    }

    def "Gradle keeps legacy options while supporting separate inherited failure policies"() {
        given:
        def extension = new DepCleanGradlePluginExtension()
        extension.ignoreDependency = ["old"]
        extension.ignoreDependencies = ["new"]
        extension.ignoreTest = true
        extension.createClassUsageCsv = true
        extension.failIfUnusedInheritedDirect = true

        expect:
        extension.getIgnoreDependencies() == ["old", "new"] as Set
        extension.isIgnoreTests()
        extension.isCreateCallGraphCsv()
        extension.isFailIfUnusedInheritedDirect()
        !extension.isFailIfUnusedInheritedTransitive()

        when:
        extension.failIfUnusedInherited = true

        then:
        extension.isFailIfUnusedInheritedDirect()
        extension.isFailIfUnusedInheritedTransitive()
    }

    def "Ignoring #name preserves the other classpaths"() {
        given:
        def project = ProjectBuilder.builder().build()
        project.plugins.apply("java")
        def extension = new DepCleanGradlePluginExtension()
        extension.ignoreConfiguration = [name]

        expect:
        DepCleanGradlePlugin.analysisConfigurations(project, extension)*.name.toSet() == remaining.toSet()

        where:
        name                   | remaining
        "compileClasspath"     | ["runtimeClasspath", "testCompileClasspath", "testRuntimeClasspath"]
        "testRuntimeClasspath" | ["compileClasspath", "runtimeClasspath", "testCompileClasspath"]
        "compile"              | ["testCompileClasspath", "testRuntimeClasspath"]
        "testCompile"          | ["compileClasspath", "runtimeClasspath"]
    }

    def "Skipping avoids resolving dependencies and registering reports"() {
        given:
        def project = ProjectBuilder.builder().build()
        project.plugins.apply("java")
        project.plugins.apply("se.kth.castor.depclean-gradle-plugin")
        project.depclean.skipDepClean = true
        project.depclean.createResultJson = true

        when:
        def task = project.tasks.getByName("debloat")

        then:
        task.analysisInputs.files.empty
        task.analysisOutputs.files.empty
        project.configurations.every { it.state.name() == "UNRESOLVED" }
    }

    private static BuildResult createRunner(File project, String argument) {
        List<String> arguments = [argument]
        if (Boolean.getBoolean("depclean.configurationCacheTest")) {
            arguments.add("--configuration-cache")
        }
        BuildResult result = GradleRunner.create()
                .withProjectDir(project)
                // The plugin under test comes from this build, not from a published artifact
                .withPluginClasspath()
                .withArguments(arguments)
                .withDebug(true)
                .build()
        return result
    }

    private static boolean compareOutputs(File expectedOutputFile, File originalOutputFile) {
        List<String> expected = expectedOutputFile.readLines().collect { it.trim() }
        List<String> actual = originalOutputFile.readLines().collect { it.trim() }
        int titleIndex = actual.findIndexOf { it.startsWith("D E P C L E A N   A N A L Y S I S   R E S U L T S") }
        assert titleIndex > 0 : "DepClean analysis header was missing from output"
        assert actual[titleIndex - 1] == "-------------------------------------------------------"
        assert actual[titleIndex + 1] == "-------------------------------------------------------"
        actual = actual.subList(titleIndex - 1, actual.size())
                .takeWhile { !it.startsWith("Analysis done in") && !it.startsWith("BUILD SUCCESSFUL") }
        return expected == actual
    }

    private static boolean checkTaskOutcome(TaskOutcome outcome) {
        return outcome == SUCCESS || outcome == UP_TO_DATE;
    }
}
