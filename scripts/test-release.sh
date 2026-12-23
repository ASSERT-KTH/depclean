#!/usr/bin/env bash
# Exercise the release coordinator in an isolated checkout with no network access.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{scripts,bin,depclean-gradle-plugin}
cp scripts/release.sh "$tmp/scripts/"
cd "$tmp"
export PATH="$tmp/bin:$PATH" TRACE="$tmp/trace"
cat >bin/mock <<'MOCK'
#!/usr/bin/env bash
set -eu
echo "${0##*/} $*" >>"$TRACE"
case "${0##*/} $*" in
  "git branch "*) echo master ;;
  "git remote "*) echo git@github.com:tester/depclean.git ;;
  "git rev-parse -q "*) exit 1 ;;
  "git rev-parse FETCH_HEAD^{commit}") echo "${TAG_SHA:-sha}" ;;
  "git rev-parse "*) echo sha ;;
  "gh release view "*isDraft*) echo "${DRAFT:-true}" ;;
  "gh pr list "*) echo "${EXISTING:-}" ;;
  "gh release view "*) exit 1 ;;
  "gh pr create "*) echo https://github.com/tester/depclean/pull/1 ;;
  "gh pr view "*mergeCommit*) echo "${MERGED_SHA:-sha}" ;;
  "gh pr view "*) echo "${PR_STATE:-MERGED}" ;;
  "gh api "*) echo "${RUN_ID:-123}" ;;
  "gh run watch "*) exit "${DEPLOY_EXIT:-0}" ;;
  "mvnw "*help:evaluate*) echo "${VERSION:-1.2.9}" ;;
  "curl "*plugins.gradle.org*) exit "${PORTAL_EXIT:-0}" ;;
  "curl "*) exit "${CENTRAL_EXIT:-0}" ;;
esac
MOCK
chmod +x bin/mock
for tool in git gh curl sleep ./mvnw scripts/set-version.sh depclean-gradle-plugin/gradlew; do
  if [[ $tool == */* ]]; then ln -s "$tmp/bin/mock" "$tool"
  else ln -s mock "bin/$tool"; fi
done

reject() {
  : >"$TRACE"
  if scripts/release.sh "$@" >output 2>&1; then
    echo "Unexpected success for $*" >&2
    exit 1
  fi
  if grep -q 'gh release edit' "$TRACE"; then exit 1; fi
}

reject release 1.2.9-SNAPSHOT
TAG_SHA=other reject finish 1.2.9
PR_STATE=CLOSED reject release 1.2.9
if grep -q 'gh api' "$TRACE"; then exit 1; fi
MERGED_SHA=other reject release 1.2.9
if grep -q 'gh api' "$TRACE"; then exit 1; fi
VERSION=1.2.8 reject publish 1.2.9
RUN_ID=invalid reject release 1.2.9
DEPLOY_EXIT=1 reject release 1.2.9
CENTRAL_EXIT=1 reject finish 1.2.9
PORTAL_EXIT=1 reject finish 1.2.9
: >"$TRACE"
DRAFT=false EXISTING=https://github.com/tester/depclean/pull/2 scripts/release.sh finish 1.2.9 >output
grep -q "pull/2" output
if grep -Eq 'gh (release edit|pr create)|git push' "$TRACE"; then exit 1; fi
PORTAL_EXIT=1 scripts/release.sh release 1.2.9 --maven-only >output
grep -Fq 'inputs[mavenOnly]=true' "$TRACE"

: >"$TRACE"
scripts/release.sh release 1.2.9 --dry-run >output
if grep -Eq 'git (switch|push)|gh (api|pr create|release edit)' "$TRACE"; then exit 1; fi

scripts/release.sh release 1.2.9 >output
grep -q 'gh pr view https://github.com/tester/depclean/pull/1' "$TRACE"
grep -Fq 'inputs[mavenOnly]=false' "$TRACE"
grep -Fq 'inputs[expectedSha]=sha' "$TRACE"
grep -q 'gh run watch 123 ' "$TRACE"
grep -q 'gh release edit 1.2.9 ' "$TRACE"
grep -q 'set-version.sh 1.2.10-SNAPSHOT' "$TRACE"
grep -q 'gh pr create .*tester:chore/next-snapshot-1.2.10-SNAPSHOT' "$TRACE"
echo 'Release coordinator tests passed'
