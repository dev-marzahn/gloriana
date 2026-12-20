#!/usr/bin/env bash
set -euo pipefail

channel=${1:?expected channel}
[[ $channel == canary || $channel == nightly ]] || exit 2

lookup() {
  local response
  if response=$(gh api "repos/$GITHUB_REPOSITORY/$1"); then
    printf '%s\n' "$response"
  elif jq -e '.status == "404"' <<< "$response" >/dev/null; then
    printf 'null\n'
  else
    exit 1
  fi
}

ref=$(lookup "git/ref/tags/$channel")
[[ $ref != null ]] || exit 0
previous=$(jq -er '.object.sha' <<< "$ref")
comparison=$(gh api "repos/$GITHUB_REPOSITORY/compare/$previous...$GITHUB_SHA")
if ! jq -e '.status == "ahead" or .status == "identical"' <<< "$comparison" >/dev/null; then
  echo "::error::Refusing to move $channel from $previous to $GITHUB_SHA. Re-run the latest build instead."
  exit 1
fi
