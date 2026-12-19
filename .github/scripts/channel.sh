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
if [[ ${2:-} == --published ]]; then
  if [[ $(jq -r '.object.sha' <<< "$ref") != "$GITHUB_SHA" ]]; then
    printf 'false\n'
    exit 0
  fi
  release=$(lookup "releases/tags/$channel")
  names=$(bash "$(dirname "$0")/package-names.sh" "$channel")
  jq --arg sha "$GITHUB_SHA" --arg channel "$channel" --arg names "$names" '
    ($names | split("\n") + ["SHA256SUMS"]) as $expected |
    .tag_name == $channel and .target_commitish == $sha and .draft == false and .prerelease == true and
    ([.assets[]?.name] | sort) == ($expected | sort) and
    all(.assets[]?; .state == "uploaded" and .size > 0 and .label == "\(.name) (\($sha))")
  ' <<< "$release"
  exit 0
fi

[[ $ref != null ]] || exit 0
previous=$(jq -er '.object.sha' <<< "$ref")
comparison=$(gh api "repos/$GITHUB_REPOSITORY/compare/$previous...$GITHUB_SHA")
if ! jq -e '.status == "ahead" or .status == "identical"' <<< "$comparison" >/dev/null; then
  echo "::error::Refusing to move $channel from $previous to $GITHUB_SHA. Re-run the latest build instead."
  exit 1
fi
