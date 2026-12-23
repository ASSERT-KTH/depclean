"""Compare complete analysis commands with a generated Java consumer on both build tools."""

import argparse
import json
import shutil
import statistics
import subprocess
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION = ET.parse(ROOT / "pom.xml").findtext("{*}version")
MAVEN = [ROOT / "mvnw", "-ntp", "-q"]
GRADLE = [ROOT / "depclean-gradle-plugin/gradlew", "--quiet", "--no-build-cache"]


def prepare(project, count):
    source = ROOT / ".github/smoke/java8"
    shutil.copy(source / "pom.xml", project)
    directory = project / "src/main/java/bench"
    directory.mkdir(parents=True)
    for index in range(count):
        (directory / f"Example{index}.java").write_text(f"""
package bench;
import org.apache.commons.io.FileUtils;
public class Example{index} {{
    public String size(long bytes) {{ return FileUtils.byteCountToDisplaySize(bytes); }}
}}
""")
    (project / "settings.gradle").write_text("""
pluginManagement { repositories { mavenLocal(); gradlePluginPortal() } }
rootProject.name = 'analysis-benchmark'
""")
    dependencies = []
    for dep in ET.parse(project / "pom.xml").findall("{*}dependencies/{*}dependency"):
        coordinate = ":".join(dep.findtext("{*}" + k) for k in ("groupId", "artifactId", "version"))
        dependencies.append(f"    implementation '{coordinate}'")
    (project / "build.gradle").write_text(f"""
plugins {{
    id 'java'
    id 'se.kth.castor.depclean-gradle-plugin' version '{VERSION}'
}}
repositories {{ mavenCentral() }}
dependencies {{
{chr(10).join(dependencies)}
}}
depclean {{
    createResultJson = true
    forkJvm = providers.gradleProperty('fork').get().toBoolean()
    includeTypeLists = providers.gradleProperty('lists').get().toBoolean()
}}
""")
    subprocess.run([*MAVEN, "test-compile"], cwd=project, check=True)
    subprocess.run([*GRADLE, "testClasses", "-Pfork=false", "-Plists=false"],
                   cwd=project, check=True)


def measure(project, command, report, args):
    samples = []
    for trial in range(args.runs + 1):
        report.unlink(missing_ok=True)
        start = time.perf_counter()
        subprocess.run(command, cwd=project, check=True, stdout=subprocess.DEVNULL)
        elapsed = time.perf_counter() - start
        nodes = json.loads(report.read_text())["children"]
        used = next(n for n in nodes if n["artifactId"] == "commons-io")
        if len(used["usage"]["mainClasses"]) != args.classes or ("allTypes" in used) != args.lists:
            raise RuntimeError("Unexpected report contents")
        if trial:
            samples.append(round(elapsed, 3))
    return {"seconds": samples, "medianSeconds": round(statistics.median(samples), 3),
            "reportBytes": report.stat().st_size}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classes", type=int, default=1000)
    parser.add_argument("--runs", type=int, default=3)
    parser.add_argument("--fork", action="store_true")
    parser.add_argument("--lists", action="store_true")
    args = parser.parse_args()
    if min(args.classes, args.runs) < 1:
        parser.error("classes and runs must be positive")
    fork, lists = str(args.fork).lower(), str(args.lists).lower()
    with tempfile.TemporaryDirectory() as temp:
        project = Path(temp)
        prepare(project, args.classes)
        maven = [*MAVEN, f"se.kth.castor:depclean-maven-plugin:{VERSION}:depclean",
                 "-DcreateResultJson=true", f"-DforkJvm={fork}", f"-DincludeTypeLists={lists}"]
        gradle = [*GRADLE, "debloat", f"-Pfork={fork}", f"-Plists={lists}"]
        result = {"version": VERSION, **vars(args)}
        for tool, command, folder in [("maven", maven, "target"), ("gradle", gradle, "build")]:
            result[tool] = measure(project, command, project / folder / "depclean-results.json", args)
        print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
