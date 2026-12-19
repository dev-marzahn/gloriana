#!/usr/bin/env bash
set -euo pipefail

version="$1"
assets_dir="$2"
changelog_file="$3"

if [ ! -d "${assets_dir}" ]; then
  echo "::error::Missing release assets directory: '${assets_dir}'" >&2
  exit 1
fi

cd "${assets_dir}"
shopt -s nullglob
assets=(*)
if [ "${#assets[@]}" -eq 0 ]; then
  echo "::error::No release assets found to publish" >&2
  exit 1
fi

gh release create "v${version}" \
  --repo "${GITHUB_REPOSITORY}" \
  --title "Gloriana v${version}" \
  --notes-file "${changelog_file}" \
  --verify-tag \
  "${assets[@]}"
