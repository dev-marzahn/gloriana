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

nightly_passed() {
  local runs ids id jobs published
  runs=$(lookup "actions/workflows/nightly.yml/runs?branch=main&head_sha=$GITHUB_SHA&status=success&per_page=100") || return 1
  ids=$(jq -r --arg sha "$GITHUB_SHA" '
    .workflow_runs[] | select(.head_branch == "main" and .head_sha == $sha and .conclusion == "success"
      and (.event == "schedule" or .event == "workflow_dispatch")) | .id
  ' <<< "$runs") || return 1
  while read -r id; do
    [[ -n $id ]] || continue
    jobs=$(lookup "actions/runs/$id/jobs?per_page=100") || return 1
    published=$(jq 'any(.jobs[]; .name == "publish / Publish the nightly prerelease" and .conclusion == "success")' \
      <<< "$jobs") || return 1
    [[ $published == true ]] && return 0
  done <<< "$ids"
  return 1
}

ref=$(lookup "git/ref/tags/$channel")
if [[ ${2:-} == --published ]]; then
  if [[ $(jq -r '.object.sha' <<< "$ref") != "$GITHUB_SHA" ]] || { [[ $channel == nightly ]] && ! nightly_passed; }; then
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
