#!/usr/bin/env bash
set -euo pipefail

printf 'gloriana-%s\n' "$1"-{arm64-v8a.apk,armeabi-v7a.apk,linux-x64.AppImage,linux-x64.deb,macos-arm64.dmg,macos-x64.dmg,windows-x64.msi,x86_64.apk}
