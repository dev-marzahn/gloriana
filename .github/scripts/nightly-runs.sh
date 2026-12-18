#!/usr/bin/env bash
set -euo pipefail

mode="${1:-}"

heavy_test_conclusion() {
  local run_id="$1"
  gh api "repos/${GITHUB_REPOSITORY}/actions/runs/${run_id}/jobs?per_page=100" \
    | jq -r '[.jobs[] | select(.name == "heavy-test") | .conclusion][0] // ""'
}

case "${mode}" in
  require-main)
    if [ "${GITHUB_REF:-}" != "refs/heads/main" ]; then
      echo "::error::Nightly runs only on main (got '${GITHUB_REF:-}')" >&2
      exit 1
    fi
    exit 0
    ;;
  already-tested)
    runs=$(gh api "repos/${GITHUB_REPOSITORY}/actions/workflows/nightly.yml/runs?branch=main&status=completed&per_page=30" \
      | jq -r --arg current_id "${GITHUB_RUN_ID:-}" \
        '.workflow_runs[] | select((.id | tostring) != $current_id and .head_branch == "main" and (.event == "schedule" or .event == "workflow_dispatch")) | "\(.id) \(.head_sha) \(.conclusion // "")"')

    while read -r run_id run_sha run_conclusion; do
      [ -z "${run_id}" ] && continue
      if [ "${run_sha}" != "${GITHUB_SHA}" ]; then
        break
      fi
      job_conclusion=$(heavy_test_conclusion "${run_id}")
      if { [ "${run_conclusion}" = "success" ] && [ "${job_conclusion}" = "success" ]; } \
        || [ "${job_conclusion}" = "failure" ]; then
        printf '%s\n' "${run_id}"
        exit 0
      fi
    done <<< "${runs}"
    exit 1
    ;;
  verify-green)
    run_ids=$(gh api "repos/${GITHUB_REPOSITORY}/actions/workflows/nightly.yml/runs?branch=main&head_sha=${GITHUB_SHA}&status=completed&per_page=100" \
      | jq -r '.workflow_runs[] | select(.head_branch == "main" and .conclusion == "success" and (.event == "schedule" or .event == "workflow_dispatch")) | .id')

    while read -r run_id; do
      [ -z "${run_id}" ] && continue
      if [ "$(heavy_test_conclusion "${run_id}")" = "success" ]; then
        printf '%s\n' "${run_id}"
        exit 0
      fi
    done <<< "${run_ids}"

    echo "::error::No successful nightly run on main found for commit ${GITHUB_SHA}. Wait for or trigger a green nightly on main before tagging a release." >&2
    exit 1
    ;;
  *)
    echo "::error::Usage: $0 <require-main|already-tested|verify-green>" >&2
    exit 2
    ;;
esac
