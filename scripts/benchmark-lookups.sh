#!/usr/bin/env bash
# Compare runs using the same JDK, machine and load. Timings are diagnostic only.
set -euo pipefail
cd "$(dirname "$0")/.."
classpath=$(mktemp)
trap 'rm -f "$classpath"' EXIT
./mvnw -ntp -pl depclean-core -am compile dependency:build-classpath -Dmdep.outputFile="$classpath"
java -cp "depclean-core/target/classes:$(cat "$classpath")" scripts/DependencyLookup.java
