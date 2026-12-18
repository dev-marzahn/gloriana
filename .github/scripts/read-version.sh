#!/usr/bin/env bash
set -euo pipefail

props_file="${1:-gradle.properties}"
if [ ! -f "${props_file}" ]; then
  echo "::error::Missing version file: '${props_file}'" >&2
  exit 1
fi

version=$(sed -n 's/^gloriana\.version=//p' "${props_file}" | head -n 1 | tr -d '[:space:]')
if [[ ! "${version}" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "::error::Invalid or missing gloriana.version in ${props_file}: '${version}'" >&2
  exit 1
fi

printf '%s\n' "${version}"
