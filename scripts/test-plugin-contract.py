"""Compare locally installed Maven and Gradle plugins on the same Java sources."""

import csv
import json
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def reports(directory):
    report = json.loads((directory / "depclean-results.json").read_text())
    fields = ("typeCount", "usedTypeCount", "usageRatio", "allTypes", "usedTypes",
              "usedOnlyByTests", "usage")
    nodes = {node["artifactId"]: {key: node.get(key) for key in fields}
             for node in report["children"]}
    with (directory / "depclean-callgraph.csv").open(newline="") as stream:
        reader = csv.reader(stream)
        header = next(reader)
        edges = sorted(reader)
        if header != ["OriginClass", "TargetClass", "TargetDependency"]:
            raise ValueError(header)
    return nodes, edges


class PluginContract(unittest.TestCase):
    def test_reports(self):
        version = ET.parse(ROOT / "pom.xml").findtext("{*}version")
        with tempfile.TemporaryDirectory() as temp:
            project = Path(temp)
            shutil.copytree(ROOT / ".github/smoke/java8", project, dirs_exist_ok=True,
                            ignore=shutil.ignore_patterns("target", "build", ".gradle"))
            dependencies = []
            for dep in ET.parse(project / "pom.xml").findall("{*}dependencies/{*}dependency"):
                gav = ":".join(dep.findtext("{*}" + k) for k in ("groupId", "artifactId", "version"))
                dependencies.append(f"    implementation '{gav}'")
            (project / "settings.gradle").write_text("""
pluginManagement { repositories { mavenLocal(); gradlePluginPortal() } }
rootProject.name = 'java8-smoke'
""")
            (project / "build.gradle").write_text(f"""
plugins {{
    id 'java'
    id 'se.kth.castor.depclean-gradle-plugin' version '{version}'
}}
repositories {{ mavenCentral() }}
dependencies {{
{chr(10).join(dependencies)}
}}
depclean {{
    createBuildDebloated = true
    createResultJson = true
    includeTypeLists = true
    createCallGraphCsv = true
}}
""")
            subprocess.run([ROOT / "mvnw", "-ntp", "test-compile",
                            f"se.kth.castor:depclean-maven-plugin:{version}:depclean",
                            "-DcreatePomDebloated=true", "-DcreateResultJson=true", "-DincludeTypeLists=true",
                            "-DcreateCallGraphCsv=true"], cwd=project, check=True)
            subprocess.run([ROOT / "depclean-gradle-plugin/gradlew", "testClasses", "debloat",
                            "--warning-mode", "fail"], cwd=project, check=True)
            nodes, edges = reports(project / "target")
            self.assertTrue(nodes["commons-io"]["usedTypes"])
            self.assertEqual([], nodes["commons-lang3"]["usedTypes"])
            self.assertTrue(edges)
            self.assertEqual((nodes, edges), reports(project / "build"))

            # Force compilation with only the proposed declarations. Neither build may
            # reuse the classes produced by the original configuration.
            pom = project / "pom-debloated.xml"
            artifacts = [dep.findtext("{*}artifactId") for dep in
                         ET.parse(pom).findall("{*}dependencies/{*}dependency")]
            self.assertEqual(["commons-io"], artifacts)
            subprocess.run([ROOT / "mvnw", "-ntp", "-f", pom, "clean", "test-compile"],
                           cwd=project, check=True)
            block = (project / "debloated-dependencies.gradle").read_text()
            self.assertIn("commons-io:commons-io:", block)
            self.assertNotIn("commons-lang3", block)
            (project / "build.gradle").write_text(
                "plugins { id 'java' }\nrepositories { mavenCentral() }\n" + block)
            subprocess.run([ROOT / "depclean-gradle-plugin/gradlew", "clean", "testClasses",
                            "--no-build-cache", "--warning-mode", "fail"], cwd=project, check=True)


if __name__ == "__main__":
    unittest.main()
