"""Exercise locally installed DepClean plugins on equivalent consumer builds."""

import csv
import json
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION = ET.parse(ROOT / "pom.xml").findtext("{*}version")
GOAL = f"se.kth.castor:depclean-maven-plugin:{VERSION}:depclean"
MVN = ROOT / "mvnw"
GRADLE = ROOT / "depclean-gradle-plugin/gradlew"


def reports(directory):
    report = json.loads((directory / "depclean-results.json").read_text())
    fields = ("type", "status", "typeCount", "usedTypeCount", "usageRatio",
              "allTypes", "usedTypes", "usedOnlyByTests", "usage", "aggregator")

    def nodes(parent):
        return sorted(((node["id"], {k: node.get(k) for k in fields}, nodes(node))
                       for node in parent["children"]), key=lambda row: row[0])

    with (directory / "depclean-callgraph.csv").open(newline="") as stream:
        reader = csv.reader(stream)
        if next(reader) != ["OriginClass", "TargetClass", "TargetDependency"]:
            raise ValueError("Unexpected call graph header")
        edges = sorted(reader)
    return nodes(report), edges


class PluginContract(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.project = Path(temp.name)
        shutil.copytree(ROOT / ".github/smoke/java8", self.project, dirs_exist_ok=True,
                        ignore=shutil.ignore_patterns("target", "build", ".gradle"))
        (self.project / "settings.gradle").write_text("""
pluginManagement { repositories { mavenLocal(); gradlePluginPortal() } }
rootProject.name = 'java8-smoke'
""")

    def analyze(self, *, expect_failure=False, **options):
        dependencies = []
        for dep in ET.parse(self.project / "pom.xml").findall("{*}dependencies/{*}dependency"):
            gav = ":".join(dep.findtext("{*}" + k) for k in ("groupId", "artifactId", "version"))
            classifier = dep.findtext("{*}classifier")
            if classifier:
                gav += ":" + classifier
            dependencies.append(f"    implementation '{gav}'")
        settings = dict(createResultJson=True, includeTypeLists=True, createCallGraphCsv=True)
        settings.update(options)
        gradle_options = [f"    {key} = {json.dumps(value)}" for key, value in settings.items()]
        (self.project / "build.gradle").write_text(f"""
plugins {{
    id 'java'
    id 'se.kth.castor.depclean-gradle-plugin' version '{VERSION}'
}}
repositories {{ maven {{ url = uri('repo') }}; mavenCentral() }}
dependencies {{
{chr(10).join(dependencies)}
}}
depclean {{
    createBuildDebloated = true
{chr(10).join(gradle_options)}
}}
""")
        props = [f"-D{key}=" + (",".join(value) if isinstance(value, list) else json.dumps(value))
                 for key, value in settings.items()]
        commands = ([MVN, "-ntp", "test-compile", GOAL, "-DcreatePomDebloated=true", *props],
                    [GRADLE, "testClasses", "debloat", "--warning-mode", "fail"])
        for command in commands:
            run = subprocess.run(command, cwd=self.project, text=True,
                                 stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            if expect_failure:
                self.assertNotEqual(0, run.returncode, run.stdout)
                self.assertIn("Build failed due to unused direct dependencies", run.stdout)
            else:
                self.assertEqual(0, run.returncode, run.stdout)

    def compare(self):
        nodes, edges = reports(self.project / "target")
        self.assertTrue(edges)
        self.assertEqual((nodes, edges), reports(self.project / "build"))
        self.assertEqual(len(nodes), len({key for key, _, _ in nodes}))
        return {key: info for key, info, _ in nodes}

    def library(self, nodes, module):
        matches = [info for key, info in nodes.items() if key.startswith(module + ":")]
        self.assertEqual(1, len(matches))
        return matches[0]

    def compile_generated(self):
        # Force recompilation using only the proposed dependencies.
        subprocess.run([MVN, "-ntp", "-f", "pom-debloated.xml", "clean", "test-compile"],
                       cwd=self.project, check=True)
        block = (self.project / "debloated-dependencies.gradle").read_text()
        (self.project / "build.gradle").write_text(
            "plugins { id 'java' }\nrepositories { maven { url = uri('repo') }; mavenCentral() }\n"
            + block)
        subprocess.run([GRADLE, "clean", "testClasses", "--no-build-cache", "--warning-mode", "fail"],
                       cwd=self.project, check=True)
        return block

    def test_classified_artifacts_survive_recompilation(self):
        # Both JARs share group, artifact, version and scope. Each owns a different class.
        repo = self.project / "repo/contract/dual/1"
        repo.mkdir(parents=True)
        (repo / "dual-1.pom").write_text("""
<project><modelVersion>4.0.0</modelVersion>
<groupId>contract</groupId><artifactId>dual</artifactId><version>1</version></project>
""")
        for name, suffix in (("Base", ""), ("Extra", "-extra")):
            source = self.project / f"{name}.java"
            source.write_text(f"package lib; public class {name} {{}}")
            classes = self.project / name
            subprocess.run(["javac", "--release", "17", "-d", classes, source], check=True)
            subprocess.run(["jar", "cf", repo / f"dual-1{suffix}.jar", "-C", classes, "."],
                           check=True)
        pom = self.project / "pom.xml"
        text = pom.read_text().split("<dependencies>")[0].replace(
            "<maven.compiler.release>8", "<maven.compiler.release>17")
        pom.write_text(text + """
<repositories><repository><id>dual-fixture</id><url>file://${project.basedir}/repo</url>
</repository></repositories>
<dependencies>
  <dependency><groupId>contract</groupId><artifactId>dual</artifactId><version>1</version></dependency>
  <dependency><groupId>contract</groupId><artifactId>dual</artifactId><version>1</version>
    <classifier>extra</classifier></dependency>
</dependencies></project>
""")
        (self.project / "src/main/java/smoke/Main.java").write_text(
            "package smoke; public class Main { lib.Base base; lib.Extra extra; }")
        self.analyze()
        nodes = self.compare()
        self.assertEqual(["lib.Base"], nodes["contract:dual:jar:1:compile"]["usedTypes"])
        self.assertEqual(["lib.Extra"], nodes["contract:dual:jar:extra:1:compile"]["usedTypes"])
        report_goal = GOAL.rsplit(":", 1)[0] + ":report"
        subprocess.run([MVN, "-ntp", report_goal], cwd=self.project, check=True)
        subprocess.run([GRADLE, "depcleanReport", "--warning-mode", "fail"],
                       cwd=self.project, check=True)
        for name in ("target/reports/depclean.html", "build/reports/depclean.html"):
            html = (self.project / name).read_text()
            self.assertIn("dual:jar:extra", html, name)
            self.assertIn("lib.Base", html, name)
            self.assertIn("lib.Extra", html, name)
        self.assertIn("contract:dual:1:extra", self.compile_generated())

    def test_reports(self):
        self.analyze()
        nodes = self.compare()
        self.assertTrue(self.library(nodes, "commons-io:commons-io")["usedTypes"])
        self.assertEqual([], self.library(nodes, "org.apache.commons:commons-lang3")["usedTypes"])
        pom = self.project / "pom-debloated.xml"
        artifacts = [dep.findtext("{*}artifactId") for dep in
                     ET.parse(pom).findall("{*}dependencies/{*}dependency")]
        self.assertEqual(["commons-io"], artifacts)
        block = self.compile_generated()
        self.assertIn("commons-io:commons-io:", block)
        self.assertNotIn("commons-lang3", block)

    def test_test_only_usage_and_ignored_tests(self):
        source = self.project / "src/test/java/smoke/Fixture.java"
        source.parent.mkdir(parents=True, exist_ok=True)
        source.write_text("package smoke; public class Fixture { "
                          "org.apache.commons.lang3.StringUtils testOnly; }")
        self.analyze(failIfUnusedDirect=True)
        lang = self.library(self.compare(), "org.apache.commons:commons-lang3")
        self.assertTrue(lang["usedOnlyByTests"])
        self.assertEqual(["smoke.Fixture"], lang["usage"]["testClasses"])
        self.analyze(ignoreTests=True)
        lang = self.library(self.compare(), "org.apache.commons:commons-lang3")
        self.assertEqual("bloated", lang["status"])
        self.assertEqual([], lang["usedTypes"])

    def test_skip_precedes_failure_and_report_generation(self):
        self.analyze(skipDepClean=True, failIfUnusedDirect=True)
        self.check_no_outputs()

    def check_no_outputs(self):
        for output in ("pom-debloated.xml", "debloated-dependencies.gradle",
                       "target/depclean-results.json", "build/depclean-results.json"):
            self.assertFalse((self.project / output).exists(), output)

    def test_failure_then_ignored_dependency_in_a_fork(self):
        self.analyze(expect_failure=True, failIfUnusedDirect=True)
        self.check_no_outputs()
        self.analyze(failIfUnusedDirect=True, forkJvm=True,
                     ignoreDependencies=["org[.]apache[.]commons:commons-lang3:.*"])
        self.assertTrue(self.library(self.compare(), "org.apache.commons:commons-lang3")["usage"]["ignored"])


if __name__ == "__main__":
    unittest.main()
