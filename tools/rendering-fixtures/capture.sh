#!/bin/sh
set -eu

dir=$(cd "$(dirname "$0")" && pwd)
exec "$dir/../sillytavern-capture/run.sh" \
  "$dir/capture.mjs" \
  "$dir/../../sharedLogic/src/jvmSharedMain/resources/renderingFixtures" \
  "$@"
