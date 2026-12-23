#!/usr/bin/env bash
set -euo pipefail

packed_app="${1:-}"
unpacked_app="${2:-}"
readonly jpackage_state_left_out_of_the_msi="./app/.jpackage.xml"
readonly package_name_added_to_the_msi="./app/.package"

if [ -z "${packed_app}" ] || [ -z "${unpacked_app}" ]; then
  echo "::error::Usage: check-unpacked-msi.sh <packed-app-dir> <unpacked-app-dir>" >&2
  exit 1
fi

listings=$(mktemp -d)
cleanup() {
  rm -rf "${listings}"
}
trap cleanup EXIT

list_files() {
  local app_dir="$1" excluded_file="$2"
  (cd "${app_dir}" && find . -type f ! -path "${excluded_file}" -print0 | LC_ALL=C sort -z | xargs -0 sha256sum)
}

list_files "${packed_app}" "${jpackage_state_left_out_of_the_msi}" >"${listings}/packed"
list_files "${unpacked_app}" "${package_name_added_to_the_msi}" >"${listings}/unpacked"

if ! diff "${listings}/packed" "${listings}/unpacked"; then
  echo "::error::The MSI doesn't unpack to the app that was packed: < is only in the app, > only in the MSI" >&2
  exit 1
fi
echo "The MSI unpacks to the $(wc -l <"${listings}/packed" | tr -d ' ') files that were packed"
