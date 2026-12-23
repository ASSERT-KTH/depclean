# Contributing to DepClean

Thanks for your interest in contributing! Bug reports, feature suggestions, documentation improvements, and pull requests are all welcome.

## Prerequisites

- Java (Open)JDK 21 or above — the Maven plugin's main sources target Java 8 bytecode (tests target Java 17), but building requires a modern JDK; CI builds with JDK 25
- No Maven or Gradle installation needed — both wrappers (`mvnw`, `gradlew`) are included

## Building the project

Clone the repository and build all Maven modules:

```bash
git clone https://github.com/ASSERT-KTH/depclean.git
cd depclean
./mvnw clean install
```

This is close to what CI runs (`./mvnw clean verify`) and executes unit tests, integration tests, and Checkstyle.

Pull requests run the main build on Linux and Windows. [macOS verification](https://github.com/ASSERT-KTH/depclean/actions/workflows/macos.yml) runs independently on pushes to `master`. To check another branch, select **Run workflow** and choose the branch in GitHub Actions.

### Checking core compatibility

CI compares the core API during artifact packaging. Run `./mvnw -ntp -Pcheck-api -pl depclean-core -am verify` to compare the core JAR with
2.4.1. Override the reference release with `-Dapi.baseline=X.Y.Z`. Binary incompatibilities
fail verification. Review source changes in `depclean-core/target/japicmp/japicmp.html`.
Normal builds also check that dependency resolution satisfies transitive version requirements.

### Gradle plugin

Gradle TestKit loads this checkout via `withPluginClasspath()`. Install the matching core first, then build the Gradle plugin. Use `publishToMavenLocal` only to try it in another project.

```bash
./mvnw -pl depclean-core -am clean install -DskipTests
cd depclean-gradle-plugin
./gradlew clean build --warning-mode fail
```

The Java 21 job also runs `./gradlew test -PconfigurationCacheTest -PtestJavaVersion=21 --no-build-cache --warning-mode fail`
from `depclean-gradle-plugin`. This uses a TestKit daemon for configuration-cache tests.
The regular suite supplies the JaCoCo coverage report.

## Code style

- Java code follows a [Google Java Style](https://google.github.io/styleguide/javaguide.html)-based configuration enforced by Checkstyle ([checkstyle.xml](checkstyle.xml)). Checkstyle runs as part of the Maven build.
- Formatting is done with [Spotless](https://github.com/diffplug/spotless) (google-java-format): run `./mvnw spotless:apply` for the Maven modules and `./gradlew spotlessApply` in `depclean-gradle-plugin`.

## Tests

- Unit tests run with `./mvnw test`.
- The Maven plugin has integration tests (`DepCleanMojoIT`) that execute real Maven builds against fixture projects under `depclean-maven-plugin/src/test/resources-its`. Their assertions compare against golden log output, which embeds exact dependency versions and jar sizes — if you change a fixture, update the expected output from the actual logs under `depclean-maven-plugin/target/maven-it/`.
- By default the integration tests fork the same Maven that runs the build (the wrapper's 3.10.x). To run them against another Maven distribution, e.g. Maven 4, point `it.maven.home` at its installation directory: `./mvnw clean verify -Dit.maven.home=/opt/apache-maven-4.0.0-rc-7`. CI only smoke-tests the plugin on the Maven 4 version listed in [build.yml](.github/workflows/build.yml), so run this locally when touching the Maven integration.
- Coverage is collected with JaCoCo and reported to [Codecov](https://codecov.io/gh/ASSERT-KTH/depclean).

### Checking the guides

After installing both plugins locally as shown below, run `python3 scripts/test-guide-examples.py`.
It uses the configuration blocks from both plugin READMEs in temporary consumer builds.
The Maven example uses the locally installed version in place of the documented release.

Run `lychee --offline --include-fragments '*.md' 'depclean-*/README.md'` to check local links,
images and anchors. The [link workflow](.github/workflows/links.yml) also checks external
destinations weekly and on manual runs.

### Measuring analysis performance

Use the same JDK, machine and dependency cache for comparisons. Install both plugins from the
checkout first. From the repository root run

```bash
./mvnw -ntp install -DskipTests -DskipITs
./depclean-gradle-plugin/gradlew -p depclean-gradle-plugin publishToMavenLocal
python3 scripts/benchmark-analysis.py --classes 1000 --runs 3
python3 scripts/benchmark-analysis.py --classes 1000 --runs 3 --fork --lists
```

The benchmark compiles a temporary project with one used and one unused library. Each measured
command regenerates the report, including process startup and report writing. It discards one
warm-up per tool and checks that every generated class appears in the usage evidence. Compare
the samples and median for each tool across revisions. Gradle may reuse a daemon. Use
`--fork` and `--lists` independently to isolate the impact of each option. The workload varies
consumer class count while keeping the dependency graph small. Use
`scripts/benchmark-lookups.sh` for the separate graph lookup benchmark.

## Submitting a pull request

Please follow the checklist in the [pull request template](.github/PULL_REQUEST_TEMPLATE/pull_request_template.md). In short:

1. Keep changes small and focused on a single problem (separate PRs for separate problems).
2. Run the build locally (`./mvnw clean verify`) and make sure it passes.
3. Reference the related issue in the PR title and description, and summarize your changes in bullet points.
4. Be ready to discuss your changes during code review.

## Releasing (maintainers only)

Releases are published to Maven Central through the [Central Publisher Portal](https://central.sonatype.com) (see the [Sonatype Maven guide](https://central.sonatype.org/publish/publish-portal-maven/)) by the [Deploy workflow](.github/workflows/deploy.yml).

The version is carried not only by the Maven POMs but also by the Gradle plugin and the READMEs. `scripts/set-version.sh <version>` updates all of them at once, and CI fails if any of them drifts from `pom.xml` (`scripts/set-version.sh --check`). Never bump versions by hand. The one exception is the Maven plugin `depclean-maven-plugin/README.md`: it documents the plugin as consumed from Maven Central, so it always shows the latest *release* and is not touched by `-SNAPSHOT` bumps (the Gradle plugin README does follow the snapshot, for local installation).

From a clean `master` checkout synced with upstream, run **`scripts/release.sh release X.Y.Z`** with an authenticated GitHub CLI. Leave the command running in a dedicated checkout. Review and merge the release PR, then approve the Deploy jobs in the `release` environment. The script watches the dispatched run, waits for Maven Central, publishes the draft GitHub release and opens the next patch snapshot PR. Review that PR separately.

The coordinator stops if master moves before dispatch or the release tag differs from the checkout at finish. For manual dispatch, supply the reviewed full commit SHA as `expectedSha`. Inspect intervening commits before retrying.

For a preview, append `--dry-run`. Run `scripts/test-release.sh` to exercise the coordinator with simulated Git, GitHub, builds and Central.

The default release requires both Plugin Portal credentials before Maven publication.
For a deliberate Maven-only release, pass `--maven-only` to `release` or to both `publish` and `finish`.
The coordinator waits up to 24 hours for review. It checks Maven Central and the Gradle plugin marker
before promoting the draft. Rerunning `finish` from clean master reuses an open snapshot PR.

For manual recovery, inspect Actions and the release tag before resuming. Use `prepare X.Y.Z` to create the version PR, `publish X.Y.Z` after syncing the merged commit to local master, or `finish X.Y.Z` after a successful deployment. If deployment failed after publishing to Central, resolve the remaining steps before finishing. Never redeploy a published version.

The workflow needs these repository secrets:

| Secret | Purpose |
| --- | --- |
| `CENTRAL_TOKEN_USERNAME` | Username part of the Central Portal [user token](https://central.sonatype.org/publish/generate-portal-token/) |
| `CENTRAL_TOKEN_PASSWORD` | Password part of the Central Portal user token |
| `GPG_PRIVATE_KEY` | Private key used to sign the artifacts |
| `GPG_PASSPHRASE` | Passphrase of that key |
| `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET` | Required for combined releases. |

Central no longer accepts a Sonatype account password for publishing, so the token has to be regenerated from the Portal when it is rotated or revoked.

## Reporting bugs and requesting features

Use the [issue tracker](https://github.com/ASSERT-KTH/depclean/issues) with the provided templates. For security vulnerabilities, please follow the [security policy](SECURITY.md) instead of opening a public issue.
