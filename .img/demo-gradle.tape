# Records .img/demo-gradle.gif with VHS (https://github.com/charmbracelet/vhs) from the project in .github/demo-gradle.
#
# The Demo workflow (.github/workflows/demo.yml) re-records it whenever the plugin changes, so the
# animation always shows the output of the current code. To record it locally, from the repository root
# (needs a Nerd Font such as "JetBrainsMono Nerd Font"):
#
#   ./mvnw -ntp install -DskipTests
#   (cd depclean-gradle-plugin && ./gradlew publishToMavenLocal -x test)
#   cp -r depclean-gradle-plugin/gradlew depclean-gradle-plugin/gradle .github/demo-gradle/
#   export ORG_GRADLE_PROJECT_depcleanVersion=$(./mvnw -q help:evaluate -Dexpression=project.version -DforceStdout)
#   (cd .github/demo-gradle && ./gradlew debloat)   # warm up the Gradle caches
#   vhs .img/demo-gradle.tape

Output .img/demo-gradle.gif

Require jq

Source .img/demo-style.tape
Set Height 1240

# The build cache would restore the debloat task without printing its report
Hide
Type "source .img/demo-shell.sh && cd .github/demo-gradle && export GRADLE_OPTS=-Dorg.gradle.caching=false && ./gradlew -q clean && rm -f debloated-dependencies.gradle && clear"
Enter
Wait
Type "clear && intro 'DepClean for Gradle' 'Find the dependencies your Java project declares but never uses.'"
Enter
Wait
Show
Sleep 3s

Hide
Type "clear && caption 1/5 'The problem' 'A small app declares three dependencies. Which ones does it really need?'"
Enter
Wait
Show
Sleep 1s
Type "cat build.gradle"
Enter
Wait
Sleep 1s
Type "grep -rh '^import' src"
Enter
Wait
Sleep 5s

Hide
Type "clear && caption 2/5 'Analyze' 'DepClean reads the bytecode to find the dependencies that are actually used.'"
Enter
Wait
Show
Sleep 1s
Type "./gradlew -q debloat"
Enter
Wait
Sleep 7s

Hide
Type "clear && caption 3/5 'Fix' 'createBuildDebloated wrote the dependencies the app really needs: guava is gone.'"
Enter
Wait
Show
Sleep 1s
Type "cat debloated-dependencies.gradle"
Enter
Wait
Sleep 5s

Hide
Type "clear && caption 4/5 'Guard in CI' 'With -Pci the build fails as soon as an unused direct dependency creeps in.'"
Enter
Wait
Show
Sleep 1s
Type "./gradlew -q debloat -Pci"
Enter
Wait
Sleep 6s

Hide
Type "clear && caption 5/5 'Report' 'createResultJson exported the analysis for dashboards and further tooling.'"
Enter
Wait
Show
Sleep 1s
Type `jq -c '.children[] | {artifactId, status, usedTypes: "\(.usedTypeCount)/\(.typeCount)"}' build/depclean-results.json`
Enter
Wait
Sleep 6s

Hide
Type "./gradlew -q clean && rm -f debloated-dependencies.gradle"
Enter
Wait
