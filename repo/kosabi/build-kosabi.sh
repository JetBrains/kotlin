#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# build-kosabi.sh <meta/buck2 checkout> <out dir>: builds Kosabi from source, with public inputs only (the fallback of
# fetch-kosabi.sh). Writes the layout fetch-kosabi.sh writes:
#   <out dir>/stubsgen_k2.jar, k2-jvm-abi-gen.jar       for the bootstrap compiler (2.5.20-dev-6103)
#   <out dir>/2.4/stubsgen_k2.jar, k2-jvm-abi-gen.jar   for the projects at language version 2.1 (compiler 2.4.20)
#   <out dir>/kosabi-gradle-plugin.jar, plugin-classpath.txt (the plugin and its runtime dependencies), SHA256SUMS
# The checkout must be at KOSABI_COMMIT. Every input jar is listed in kosabi-inputs.txt with its sha256; they are
# downloaded once to $KOSABI_INPUTS (default ~/.cache/kosabi-inputs) and verified. Needs JDK 21 (JAVA_HOME), python3,
# curl and git. OFFLINE=1 builds the Gradle plugin offline.
set -euo pipefail
if command -v sha256sum > /dev/null; then sha256() { sha256sum "$1" | cut -d" " -f1; }
else sha256() { shasum -a 256 "$1" | cut -d" " -f1; }; fi  # macOS
download() { # <url> <file>: once; curl retries transient failures (HTTP 429 and 5xx included)
  [ -f "$2" ] && return 0
  curl -fsSL --retry 5 --retry-delay 3 --retry-connrefused -o "$2.part" "$1" || {
    echo "build-kosabi: could not download $1 (curl exit $?)" >&2; rm -f "$2.part"; exit 1; }
  mv "$2.part" "$2"
}
KOSABI_COMMIT=d717059f8c9b07d6bd46f3a0a8a9f00fa79c65b2
BUCK2=$(cd "${1:?meta/buck2 checkout}" && pwd -P); OUT=$(mkdir -p "${2:?out dir}" && cd "$2" && pwd -P)
HERE=$(cd "$(dirname "$0")" && pwd -P); ROOT=$(cd "$HERE/../.." && pwd -P)
INPUTS=${KOSABI_INPUTS:-$HOME/.cache/kosabi-inputs}; mkdir -p "$INPUTS"
: "${JAVA_HOME:?JDK 21}"
[ "$(git -C "$BUCK2" rev-parse HEAD)" = "$KOSABI_COMMIT" ] || { echo "build-kosabi: $BUCK2 is not at $KOSABI_COMMIT" >&2; exit 1; }
SRC=$BUCK2/prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins
[ -d "$SRC/kosabi" ] || { echo "build-kosabi: no Kosabi sources under $SRC" >&2; exit 1; }

grep -v '^#' "$HERE/kosabi-inputs.txt" | while read -r group name version sha url; do
  f=$INPUTS/$name-$version.jar
  download "$url" "$f"
  [ "$(sha256 "$f")" = "$sha" ] || { echo "build-kosabi: $url does not match its pinned sha256 $sha" >&2; rm -f "$f"; exit 1; }
done

rm -rf "${OUT:?}"/*.jar "$OUT/2.4"
python3 "$HERE/build-kosabi.py" "$SRC" 2.5.20-dev-6103 "$INPUTS" "$OUT"
python3 "$HERE/build-kosabi.py" "$SRC" 2.4.20 "$INPUTS" "$OUT/2.4"

# The Gradle plugin, with reproducible archives.
INIT=$(mktemp); trap 'rm -f "$INIT"' EXIT
echo 'allprojects { tasks.withType(AbstractArchiveTask).configureEach { preserveFileTimestamps = false; reproducibleFileOrder = true } }' > "$INIT"
# GRADLE_ARGS without its -x/--exclude-task exclusions: what applies to every Gradle build, this one included.
common_gradle_args() { local skip=0 a; for a in ${GRADLE_ARGS:-}; do
  if [ $skip = 1 ]; then skip=0; continue; fi
  case $a in -x|--exclude-task) skip=1 ;; -x?*|--exclude-task=*) ;; *) printf '%s\n' "$a" ;; esac
done; }
ARGS=(-q -I "$INIT"); [ "${OFFLINE:-0}" = 1 ] && ARGS+=(--offline)
while IFS= read -r a; do ARGS+=("$a"); done < <(common_gradle_args)
"$ROOT/gradlew" "${ARGS[@]}" -p "$SRC/kosabi/gradle" jar
cp "$(ls "$SRC"/kosabi/gradle/build/libs/kosabi-gradle-plugin-*.jar | head -1)" "$OUT/kosabi-gradle-plugin.jar"
echo "$OUT/kosabi-gradle-plugin.jar:$INPUTS/kotlin-metadata-jvm-2.4.20.jar:$INPUTS/asm-9.7.jar" > "$OUT/plugin-classpath.txt"
(cd "$OUT" && for f in kosabi-gradle-plugin.jar stubsgen_k2.jar k2-jvm-abi-gen.jar 2.4/stubsgen_k2.jar 2.4/k2-jvm-abi-gen.jar; do echo "$(sha256 "$f")  $f"; done > SHA256SUMS)
cat "$OUT/SHA256SUMS"
