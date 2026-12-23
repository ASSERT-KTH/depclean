#!/usr/bin/env bash
#
# Drives a DepClean release end to end, with separate commands for resuming.
#
#   scripts/release.sh release <X.Y.Z>   prepare, wait for merge, deploy, wait for approval, finish
#
#   scripts/release.sh prepare <X.Y.Z>   bump every version reference, sanity-build, open the release PR
#   scripts/release.sh publish <X.Y.Z>   dispatch the Deploy workflow on master and wait for it
#   scripts/release.sh finish  <X.Y.Z>   publish the draft GitHub release, open the next-SNAPSHOT PR
#
# Options:  --maven-only   explicitly omit the Gradle plugin
#           --dry-run   print the commands that would change something instead of running them
# Env:      DEPCLEAN_REPO   GitHub repository to release from (default: ASSERT-KTH/depclean)
#
# Flow: prepare -> merge the PR -> publish -> approve the run in the `release`
# environment -> finish. Each step checks its own preconditions and can be re-run.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."

REPO=${DEPCLEAN_REPO:-ASSERT-KTH/depclean}
REPO_URL="https://github.com/$REPO.git"
CENTRAL_BASE="https://repo1.maven.org/maven2/se/kth/castor/depclean-maven-plugin"
RELEASE_RE='^[0-9]+\.[0-9]+\.[0-9]+$'
DRY_RUN=0
MAVEN_ONLY=false

die()  { echo "error: $*" >&2; exit 1; }
info() { echo "==> $*"; }

# run <cmd...>: executes, or only prints under --dry-run
run() {
  if [[ $DRY_RUN -eq 1 ]]; then
    printf '[dry-run]'; printf ' %q' "$@"; echo
  else
    "$@"
  fi
}

need() { command -v "$1" >/dev/null || die "'$1' is required"; }

pom_version() {
  ./mvnw -ntp -q help:evaluate -Dexpression=project.version -DforceStdout
}

# Owner of the `origin` remote; PR heads are pushed there (fork or upstream alike).
origin_owner() {
  git remote get-url origin | sed -E 's#^.*github\.com[:/]([^/]+)/.*$#\1#'
}

require_clean_master() {
  [[ -z "$(git status --porcelain)" ]] || die "working tree is not clean"
  [[ "$(git branch --show-current)" == master ]] || die "must be on master"
  git fetch --quiet "$REPO_URL" master
  [[ "$(git rev-parse HEAD)" == "$(git rev-parse FETCH_HEAD)" ]] \
    || die "local master differs from $REPO master; sync first (git merge --ff-only FETCH_HEAD)"
}

# open_pr <branch> <title> <body>
open_pr() {
  local branch=$1 title=$2 body=$3
  run git push --set-upstream origin "$branch"
  pr_url=$(run gh pr create --repo "$REPO" --base master --head "$(origin_owner):$branch" \
    --title "$title" --body "$body")
  echo "$pr_url"
}

next_snapshot() {
  local IFS=. ; read -r major minor patch <<<"$1"
  echo "$major.$minor.$((patch + 1))-SNAPSHOT"
}

# ---------------------------------------------------------------------------

cmd_prepare() {
  local v=$1
  local branch="release/$v"
  require_clean_master
  ! git rev-parse -q --verify "refs/heads/$branch" >/dev/null || die "branch $branch already exists"
  ! gh release view "$v" --repo "$REPO" >/dev/null 2>&1 || die "release $v already exists on $REPO"

  info "bumping all version references to $v"
  run git switch -c "$branch"
  run scripts/set-version.sh "$v"

  info "sanity build (no tests)"
  run ./mvnw -ntp -q clean install -DskipTests -DskipITs
  run ./depclean-gradle-plugin/gradlew -p depclean-gradle-plugin -q build -x test

  run git add -u
  run git commit -m "release: bump version to $v"
  open_pr "$branch" "release: bump version to $v" \
"Prepares the $v release: every version reference is set to \`$v\` via \`scripts/set-version.sh\`.

For a manual deployment after merge, run \`scripts/release.sh publish $v\`."
}

cmd_publish() {
  local v=$1 run_id url expected
  expected=$(git rev-parse HEAD)
  require_clean_master
  [[ "$(pom_version)" == "$v" ]] || die "master pom.xml is at $(pom_version), not $v; merge the release PR first"
  local tags
  tags=$(git ls-remote --tags "$REPO_URL" "refs/tags/$v")
  [[ -z "$tags" ]] || die "tag $v already exists on $REPO"
  info "dispatching Deploy on $REPO master for $v"
  run_id=$(run gh api --method POST -H 'X-GitHub-Api-Version: 2026-03-10' \
    "repos/$REPO/actions/workflows/deploy.yml/dispatches" \
    -f ref=master -F "inputs[mavenOnly]=$MAVEN_ONLY" -f "inputs[expectedSha]=$expected" -f "inputs[newVersion]=$v" --jq .workflow_run_id)
  if [[ $DRY_RUN -eq 1 ]]; then
    echo "$run_id"
    return
  fi
  [[ "$run_id" =~ ^[0-9]+$ ]] || die "missing Deploy run ID; check Actions before retrying"
  url="https://github.com/$REPO/actions/runs/$run_id"
  info "run started: $url"
  info "approve it in the 'release' environment when prompted; waiting for completion..."
  if gh run watch "$run_id" --repo "$REPO" --exit-status >/dev/null 2>&1; then
    info "Deploy succeeded for $v"
  else
    die "Deploy run failed or was cancelled: $url"
  fi
}

cmd_finish() {
  local v=$1 next branch existing draft
  need curl
  local marker=se.kth.castor.depclean-gradle-plugin.gradle.plugin
  local portal=https://plugins.gradle.org/m2/se/kth/castor/depclean-gradle-plugin
  info "waiting for published artifacts for $v"
  local i
  for ((i = 0; i < 60; i++)); do
    if curl --connect-timeout 10 --max-time 30 -fsIL "$CENTRAL_BASE/$v/depclean-maven-plugin-$v.pom" -o /dev/null &&
      { [[ $MAVEN_ONLY == true ]] || curl --connect-timeout 10 --max-time 30 -fsIL "$portal/$marker/$v/$marker-$v.pom" -o /dev/null; }; then
      break
    fi
    [[ $DRY_RUN -eq 0 ]] || break
    sleep 60
  done
  ((i < 60)) || die "$v missing published artifacts after 60 attempts"

  # Verify the checkout before changing the public release.
  [[ -z "$(git status --porcelain)" ]] || die "working tree is not clean"
  [[ "$(git branch --show-current)" == master ]] || die "must be on master"
  git fetch --quiet "$REPO_URL" master
  run git merge --ff-only FETCH_HEAD

  [[ "$DRY_RUN" == 1 || "$(pom_version)" == "$v" ]] || die "master is no longer at $v"
  if [[ $DRY_RUN == 0 ]]; then
    git fetch --quiet "$REPO_URL" "refs/tags/$v"
    [[ "$(git rev-parse 'FETCH_HEAD^{commit}')" == "$(git rev-parse HEAD)" ]] \
      || die "release tag $v does not match master"
  fi
  if [[ $DRY_RUN == 0 ]]; then
    draft=$(gh release view "$v" --repo "$REPO" --json isDraft --jq .isDraft)
    [[ $draft == true || $draft == false ]] || die "unknown release state"
  fi
  if [[ $DRY_RUN == 1 || $draft == true ]]; then
    info "publishing draft GitHub release $v"
    run gh release edit "$v" --repo "$REPO" --draft=false --latest
  fi
  next=$(next_snapshot "$v")
  branch="chore/next-snapshot-$next"
  if [[ $DRY_RUN == 0 ]]; then
    existing=$(gh pr list --repo "$REPO" --base master --head "$branch" --state open \
      --json headRepositoryOwner,url --jq ".[] | select(.headRepositoryOwner.login == \"$(origin_owner)\") | .url")
    if [[ -n $existing ]]; then
      info "snapshot PR already open at $existing"
      return
    fi
  fi
  info "bumping to $next"
  run git switch -c "$branch"
  run scripts/set-version.sh "$next"
  run git add -u
  run git commit -m "chore: bump version to $next"
  open_pr "$branch" "chore: bump version to $next" \
"Post-release housekeeping after $v: all version references move to \`$next\` via \`scripts/set-version.sh\`."
}

# ---------------------------------------------------------------------------

cmd_release() {
  local v=$1 state merged
  cmd_prepare "$v"
  info "waiting for the release PR to be reviewed and merged"
  if [[ $DRY_RUN == 1 ]]; then
    info "after merge: deploy $v, wait for approval and Central, then open $(next_snapshot "$v") PR"
    return
  fi
  local deadline=$((SECONDS + 86400))
  while true; do
    (( SECONDS < deadline )) || die "review timed out. After merge, resume with publish $v"
    state=$(gh pr view "$pr_url" --json state --jq .state)
    case "$state" in
      MERGED) break ;;
      OPEN) sleep 20 ;;
      *) die "release PR was not merged ($state)" ;;
    esac
  done
  [[ -z "$(git status --porcelain)" ]] || die "working tree changed while waiting"
  git switch master
  git fetch --quiet "$REPO_URL" master
  git merge --ff-only FETCH_HEAD
  merged=$(gh pr view "$pr_url" --json mergeCommit --jq .mergeCommit.oid)
  [[ "$(git rev-parse HEAD)" == "$merged" ]] || die "master has moved beyond the release PR ($merged)"
  cmd_publish "$v"
  cmd_finish "$v"
}

args=()
for a in "$@"; do
  case "$a" in
    --maven-only) MAVEN_ONLY=true ;;
    --dry-run) DRY_RUN=1 ;;
    *) args+=("$a") ;;
  esac
done
set -- "${args[@]+"${args[@]}"}"

cmd=${1:-}
version=${2:-}
case "$cmd" in
  release|prepare|publish|finish)
    [[ $# -eq 2 ]] || die "usage: $0 $cmd <X.Y.Z> [--dry-run]"
    [[ "$version" =~ $RELEASE_RE ]] || die "invalid release version '$version' (expected X.Y.Z)"
    need gh; need git
    gh auth status >/dev/null 2>&1 || die "gh is not authenticated (gh auth login)"
    "cmd_$cmd" "$version"
    ;;
  -h|--help|"")
    sed -n '3,/^set -euo/p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'
    [[ -n "$cmd" ]] || exit 1
    ;;
  *)
    die "unknown command '$cmd' (release|prepare|publish|finish)"
    ;;
esac
