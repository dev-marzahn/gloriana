#!/usr/bin/env bash
set -euo pipefail

volname="${1:-}"
srcfolder="${2:-}"
output_path="${3:-}"
readonly max_attempts=5
readonly retry_delay=5

if [ -z "${volname}" ] || [ -z "${srcfolder}" ] || [ -z "${output_path}" ]; then
  echo "::error::Usage: create-dmg.sh <volname> <srcfolder> <output-path>" >&2
  exit 1
fi

output_file=$(mktemp)
cleanup() {
  rm -f "${output_file}"
}
trap cleanup EXIT

attempt=1
while [ "${attempt}" -le "${max_attempts}" ]; do
  status=0
  hdiutil create -volname "${volname}" -srcfolder "${srcfolder}" -ov -format ULMO "${output_path}" \
    >"${output_file}" 2>&1 || status=$?
  if [ "${status}" -eq 0 ]; then
    cat "${output_file}"
    exit 0
  fi

  cat "${output_file}" >&2
  if ! grep -Fq "Resource busy" "${output_file}" || [ "${attempt}" -eq "${max_attempts}" ]; then
    exit "${status}"
  fi

  echo "hdiutil create failed with Resource busy (attempt ${attempt}/${max_attempts}); retrying in ${retry_delay}s" >&2
  sleep "${retry_delay}"
  attempt=$((attempt + 1))
done
