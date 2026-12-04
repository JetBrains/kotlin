#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# identity.sh <config> <out.json>: a clean `:kotlin-compiler:dist` build in a config of bench.sh, then the
# SHA-256 of every main class file of the repository (class_hashes.py). Compare two outputs with
# ../bench/compare_hashes.py.
set -u
CFG=${1:?config}; OUT=$(cd "$(dirname "${2:?out.json}")" && pwd)/$(basename "$2")
HERE=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$HERE/../../.." && pwd)
export KOSABI_REUSE=false
case $CFG in
  stock) A="-Pkosabi.enabled=false" ;;
  chained|flat) A="-I $HERE/kosabi.init.gradle -Pkosabi.pluginJars=${KOSABI_PLUGIN_JARS:?} -Pkosabi.pluginDir=${KOSABI_JARS:?} -Pkosabi.javaAbi=stripped -Pkosabi.modesFile=$HERE/kosabi-modes.$CFG.properties" ;;
  *) echo "unknown config $CFG" >&2; exit 2 ;;
esac
cd "$ROOT" || exit 1
./gradlew --offline -q clean ${GRADLE_ARGS:-} > /dev/null 2>&1
./gradlew --offline --no-build-cache $A :kotlin-compiler:dist ${GRADLE_ARGS:-} > "$OUT.log" 2>&1
echo "build exit code $?"
python3 "$HERE/class_hashes.py" "$ROOT" "$OUT"
