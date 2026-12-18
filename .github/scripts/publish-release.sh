#!/usr/bin/env bash
set -euo pipefail

channel="${1:-}"
version="${2:-}"
assets_dir="${3:-}"
changelog_file="${4:-}"

if [ -z "${assets_dir}" ] || [ ! -d "${assets_dir}" ]; then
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

if [ "${channel}" = "release" ]; then
  gh release create "v${version}" \
    --repo "${GITHUB_REPOSITORY}" \
    --title "Gloriana v${version}" \
    --notes-file "${changelog_file}" \
    --verify-tag \
    "${assets[@]}"
  exit 0
fi

case "${channel}" in
  canary)
    title="Gloriana Canary"
    notes="Automated canary build from \`main\` (commit ${GITHUB_SHA}). The nightly heavy test suite has not run on this build yet."
    ;;
  nightly)
    title="Gloriana Nightly"
    notes="Automated nightly build from \`main\` (commit ${GITHUB_SHA}) after the heavy test suite passed."
    ;;
  *)
    echo "::error::Unsupported channel: '${channel}'" >&2
    exit 1
    ;;
esac

if existing_assets=$(gh release view "${channel}" --repo "${GITHUB_REPOSITORY}" --json assets --jq '.assets[].name' 2>/dev/null); then
  gh release upload "${channel}" \
    --repo "${GITHUB_REPOSITORY}" \
    --clobber \
    "${assets[@]}"
  gh api -X PATCH "repos/${GITHUB_REPOSITORY}/git/refs/tags/${channel}" \
    -f "sha=${GITHUB_SHA}" \
    -F force=true >/dev/null
  gh release edit "${channel}" \
    --repo "${GITHUB_REPOSITORY}" \
    --target "${GITHUB_SHA}" \
    --prerelease \
    --latest=false \
    --title "${title}" \
    --notes "${notes}"
  while IFS= read -r old_asset; do
    [ -z "${old_asset}" ] && continue
    if [ ! -f "${old_asset}" ]; then
      gh release delete-asset "${channel}" "${old_asset}" --repo "${GITHUB_REPOSITORY}" --yes
    fi
  done <<< "${existing_assets}"
else
  gh release create "${channel}" \
    --repo "${GITHUB_REPOSITORY}" \
    --target "${GITHUB_SHA}" \
    --prerelease \
    --latest=false \
    --title "${title}" \
    --notes "${notes}" \
    "${assets[@]}"
fi
