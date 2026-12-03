#!/bin/sh
set -eu

cd "$(dirname "$0")"
cases_dir=../../sharedLogic/src/jvmTest/resources/promptGoldens

if [ "$#" -gt 0 ]; then
  cases="$*"
else
  cases=$(cd "$cases_dir" && for dir in */; do printf '%s ' "${dir%/}"; done)
fi

for case_name in $cases; do
  CASE="$case_name" docker compose down --volumes --remove-orphans >/dev/null 2>&1
  CASE="$case_name" docker compose up --force-recreate --abort-on-container-exit --exit-code-from capture capture 2>&1 \
    | grep -v '^sillytavern-' || true
  CASE="$case_name" docker compose ps --all --format '{{.Service}} {{.ExitCode}}' | grep -q '^capture 0$'
done

CASE=none docker compose down --volumes --remove-orphans >/dev/null 2>&1
