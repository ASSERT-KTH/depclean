# Records .img/demo.gif with VHS (https://github.com/charmbracelet/vhs) from the project in .github/demo.
#
# The Demo workflow (.github/workflows/demo.yml) re-records it whenever the plugin changes, so the
# animation always shows the output of the current code. To record it locally, from the repository root
# (needs a Nerd Font such as "JetBrainsMono Nerd Font"):
#
#   ./mvnw -ntp install -DskipTests
#   export MAVEN_ARGS="-ntp -Ddepclean.version=$(./mvnw -q help:evaluate -Dexpression=project.version -DforceStdout)"
#   mvn -f .github/demo/pom.xml clean verify dependency:tree  # warm up the local repository
#   vhs .img/demo.tape

Output .img/demo.gif

Require mvn
Require jq

Source .img/demo-style.tape
Set Height 1060

Hide
Type "source .img/demo-shell.sh && cd .github/demo && mvn -q clean && rm -f pom-debloated.xml && clear"
Enter
Wait
Type "clear && intro 'DepClean for Maven' 'Find the dependencies your Java project declares but never uses.'"
Enter
Wait
Show
Sleep 3s

Hide
Type "clear && caption 1/6 'The problem' 'A small app declares three dependencies. Which ones does it really need?'"
Enter
Wait
Show
Sleep 1s
Type "mvn -q dependency:tree -DoutputFile=/dev/stdout"
Enter
Wait
Sleep 1s
Type "grep -rh '^import' src"
Enter
Wait
Sleep 4s

Hide
Type "clear && caption 2/6 'Set up' 'Add the plugin to the build. Here it also writes a debloated POM and a JSON report.'"
Enter
Wait
Show
Sleep 1s
Type "grep -B2 -A13 'depclean-maven-plugin' pom.xml"
Enter
Wait
Sleep 5s

Hide
Type "clear && caption 3/6 'Analyze' 'Every build now reads the bytecode to find the dependencies that are actually used.'"
Enter
Wait
Show
Sleep 1s
Type "mvn -q verify"
Enter
Wait
Sleep 7s

Hide
Type "clear && caption 4/6 'Fix' 'pom-debloated.xml drops guava and declares the transitive dependencies in use.'"
Enter
Wait
Show
Sleep 1s
Type "mvn -q -f pom-debloated.xml dependency:tree -DoutputFile=/dev/stdout"
Enter
Wait
Sleep 5s

Hide
Type "clear && caption 5/6 'Guard in CI' 'Fail the build as soon as an unused direct dependency creeps in.'"
Enter
Wait
Show
Sleep 1s
Type "mvn -q verify -DfailIfUnusedDirect=true"
Enter
Wait
Sleep 6s

Hide
Type "clear && caption 6/6 'Report' 'depclean-results.json holds the analysis for dashboards and further tooling.'"
Enter
Wait
Show
Sleep 1s
Type `jq -c '.children[] | {artifactId, status, usedTypes: "\(.usedTypeCount)/\(.typeCount)"}' target/depclean-results.json`
Enter
Wait
Sleep 6s

Hide
Type "mvn -q clean && rm -f pom-debloated.xml"
Enter
Wait
