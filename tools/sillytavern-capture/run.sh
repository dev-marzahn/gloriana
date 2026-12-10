#!/bin/sh
set -eu

capture_script=$1
data_dir=$2
shift 2

runner_dir=$(cd "$(dirname "$0")" && pwd)
cd "$runner_dir"

if [ "$#" -gt 0 ]; then
  items="$*"
else
  items=$(cd "$data_dir" && for dir in */; do printf '%s ' "${dir%/}"; done)
fi

for item in $items; do
  CAPTURE_SCRIPT="$capture_script" DATA_DIR="$data_dir" ITEM="$item" \
    docker compose down --volumes --remove-orphans >/dev/null 2>&1
  log=$(mktemp)
  if ! CAPTURE_SCRIPT="$capture_script" DATA_DIR="$data_dir" ITEM="$item" \
    docker compose up --force-recreate --abort-on-container-exit --exit-code-from capture capture >"$log" 2>&1; then
    grep -v '^sillytavern-' "$log" >&2 || true
    rm -f "$log"
    exit 1
  fi
  grep -v '^sillytavern-' "$log" || true
  rm -f "$log"
done

CAPTURE_SCRIPT="$capture_script" DATA_DIR="$data_dir" ITEM=none \
  docker compose down --volumes --remove-orphans >/dev/null 2>&1
