#!/usr/bin/env bash
set -euo pipefail

run_ids=$(gh api "repos/${GITHUB_REPOSITORY}/actions/workflows/nightly.yml/runs?branch=main&head_sha=${GITHUB_SHA}&status=completed&per_page=100" \
  | jq -r '.workflow_runs[] | select(.head_branch == "main" and .conclusion == "success" and (.event == "schedule" or .event == "workflow_dispatch")) | .id')

while read -r run_id; do
  [ -z "${run_id}" ] && continue
  conclusion=$(gh api "repos/${GITHUB_REPOSITORY}/actions/runs/${run_id}/jobs?per_page=100" \
    | jq -r '[.jobs[] | select(.name == "heavy-test") | .conclusion][0] // ""')
  if [ "$conclusion" = success ]; then
    if [[ ${1:-} == --published ]]; then
      published=$(bash "$(dirname "$0")/channel.sh" nightly --published)
      [[ $published == true ]] || exit 0
    fi
    printf '%s\n' "$run_id"
    exit 0
  fi
done <<< "$run_ids"
