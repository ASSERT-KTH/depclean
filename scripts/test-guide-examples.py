"""Run the README configurations against locally installed plugins in disposable projects."""

import csv
import json
import re
import shlex
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION = ET.parse(ROOT / "pom.xml").findtext("{*}version")


def examples(plugin, language):
    guide = ROOT / f"depclean-{plugin}-plugin/README.md"
    return re.findall(rf"^```{language}\n(.*?)^```$", guide.read_text(), re.M | re.S)


class GuideExamples(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.project = Path(temp.name)
        shutil.copytree(ROOT / ".github/smoke/java8", self.project, dirs_exist_ok=True,
                        ignore=shutil.ignore_patterns("target", "build", ".gradle"))

    def check_reports(self, directory):
        report = json.loads((directory / "depclean-results.json").read_text())
        self.assertEqual({"used", "bloated"}, {node["status"] for node in report["children"]})
        with (directory / "depclean-callgraph.csv").open(newline="") as stream:
            edges = list(csv.DictReader(stream))
        self.assertTrue(any(edge["OriginClass"] == "smoke.Main" for edge in edges))

    def test_maven(self):
        plugin, policy, reporting = examples("maven", "xml")
        # Maven examples advertise the release. Exercise the code under review instead.
        def local_version(xml):
            element = ET.fromstring(xml)
            element.find(".//version").text = VERSION
            return ET.tostring(element, encoding="unicode")

        pom = self.project / "pom.xml"
        template = pom.read_text().replace("</build>", "<plugins>{plugin}</plugins></build>")
        template = template.replace("</project>", local_version(reporting) + "</project>")
        pom.write_text(template.replace("{plugin}", local_version(plugin)))
        command = [ROOT / "mvnw", "-ntp", "verify"]
        subprocess.run(command, cwd=self.project, check=True)
        self.check_reports(self.project / "target")
        # Resolve the standalone report goal from the documented command.
        report = next(cmd for cmd in examples("maven", "bash") if cmd.strip().endswith(":report"))
        executable, goal = shlex.split(report)
        self.assertEqual("mvn", executable)
        release = ET.fromstring(plugin).findtext("version")
        self.assertIn(f":{release}:", goal)
        subprocess.run([ROOT / "mvnw", "-ntp", goal.replace(f":{release}:", f":{VERSION}:")],
                       cwd=self.project, check=True)
        self.assertIn("commons-io", (self.project / "target/reports/depclean.html").read_text())

        strict = plugin.replace("</configuration>", policy + "</configuration>")
        pom.write_text(template.replace("{plugin}", local_version(strict)))
        result = subprocess.run(command, cwd=self.project, text=True,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        self.assertNotEqual(0, result.returncode, result.stdout)
        self.assertIn("Build failed due to unused direct dependencies", result.stdout)

    def test_gradle(self):
        settings, build = examples("gradle", "groovy")
        (self.project / "settings.gradle").write_text(settings)
        dependencies = ET.parse(self.project / "pom.xml").findall("{*}dependencies/{*}dependency")
        coordinates = [":".join(dep.findtext("{*}" + field)
                               for field in ("groupId", "artifactId", "version"))
                       for dep in dependencies]
        declarations = "".join(f"    implementation '{gav}'\n" for gav in coordinates)
        (self.project / "build.gradle").write_text(
            build + "repositories { mavenCentral() }\ndependencies {\n" + declarations + "}\n")
        subprocess.run([ROOT / "depclean-gradle-plugin/gradlew", "testClasses", "debloat",
                        "depcleanReport", "--warning-mode", "fail"], cwd=self.project, check=True)
        self.check_reports(self.project / "build")
        self.assertIn("commons-io", (self.project / "build/reports/depclean.html").read_text())


if __name__ == "__main__":
    unittest.main()
