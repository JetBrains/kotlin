#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# fetch-kosabi.sh <out dir>: downloads the prebuilt Kosabi jars (built from meta/buck2 d717059f8c9b) from KOSABI_RELEASE
# and the Gradle plugin's runtime dependencies from Maven Central, and verifies every file against the sha256s pinned
# in kosabi-release.sha256 and kosabi-inputs.txt. Writes:
#   <out dir>/stubsgen_k2.jar, k2-jvm-abi-gen.jar (2.5.20-dev-6103), <out dir>/2.4/ (2.4.20),
#   <out dir>/kosabi-gradle-plugin.jar, <out dir>/plugin-classpath.txt (for -Pkotlin.build.kosabi.plugin).
# build-kosabi.sh builds the same sources instead.
set -euo pipefail
if command -v sha256sum > /dev/null; then sha256() { sha256sum "$1" | cut -d" " -f1; }
else sha256() { shasum -a 256 "$1" | cut -d" " -f1; }; fi  # macOS
download() { # <url> <file>: once; curl retries transient failures (HTTP 429 and 5xx included)
  [ -f "$2" ] && return 0
  curl -fsSL --retry 5 --retry-delay 3 --retry-connrefused -o "$2.part" "$1" || {
    echo "fetch-kosabi: could not download $1 (curl exit $?)" >&2; rm -f "$2.part"; exit 1; }
  mv "$2.part" "$2"
}
# The release the jars come from: meta/buck2's `latest` release. It moves with every push to main, so
# kosabi-release.sha256 pins every asset by sha256 and a changed asset fails below. A dated release tag works too.
KOSABI_RELEASE=${KOSABI_RELEASE:-https://github.com/meta/buck2/releases/download/latest}
OUT=$(mkdir -p "${1:?out dir}" && cd "$1" && pwd -P); HERE=$(cd "$(dirname "$0")" && pwd -P)
INPUTS=${KOSABI_INPUTS:-$HOME/.cache/kosabi-inputs}; mkdir -p "$INPUTS" "$OUT/2.4"
get() { # <url> <file> <sha256> [release]
  download "$1" "$2"
  [ "$(sha256 "$2")" = "$3" ] && return 0
  rm -f "$2"
  echo "fetch-kosabi: $1 does not match its pinned sha256 $3." >&2
  if [ "${4:-}" = release ]; then
    echo "fetch-kosabi: the release at $KOSABI_RELEASE has moved on: set KOSABI_RELEASE to a dated release tag, update kosabi-release.sha256, or use build-kosabi.sh." >&2
  fi
  exit 1
}
grep -v '^#' "$HERE/kosabi-release.sha256" | while read -r sha asset dest; do
  get "$KOSABI_RELEASE/$asset" "$OUT/$dest" "$sha" release
done
grep -v '^#' "$HERE/kosabi-inputs.txt" | while read -r group name version sha url; do
  case $name-$version in
    kotlin-metadata-jvm-2.4.20|asm-9.7|asm-tree-9.7|kotlin-metadata-jvm-2.5.20-dev-6103|kotlin-stdlib-2.5.20-dev-6103) get "$url" "$INPUTS/$name-$version.jar" "$sha" ;;
  esac
done
echo "$OUT/kosabi-gradle-plugin.jar:$INPUTS/kotlin-metadata-jvm-2.4.20.jar:$INPUTS/asm-9.7.jar" > "$OUT/plugin-classpath.txt"
echo "fetch-kosabi: $OUT"
