#!/usr/bin/env bash
# Also check workflows that do not run on pull requests, including local composite actions.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

git grep -nE '^[[:space:]]*(-[[:space:]]+)?uses:[[:space:]]+' -- \
  '.github/workflows/*.yml' '.github/workflows/*.yaml' '.github/actions/*/action.y*ml' |
  awk '{
    sub(/^.*uses:[[:space:]]+/, "", $0)
    gsub(/["\047]/, "", $1)
    if ($1 ~ /^\.\//) next
    split($1, ref, "@")
    if (length(ref[2]) != 40 || ref[2] !~ /^[0-9a-fA-F]+$/) {
      print "Expected a full commit SHA for " $1
      failed = 1
    }
  } END {exit failed}'
