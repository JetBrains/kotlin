#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# identity.sh <config> <out.json>: a clean `:kotlin-compiler:dist` build in a configuration of bench/configs (the
# same arguments bench/bench2.sh uses), then the SHA-256 of every main class file of the repository
# (class_hashes.py). Compare two outputs with compare_hashes.py. Env: KOSABI_PLUGIN_JARS, KOSABI_JARS, GRADLE_ARGS,
# CFG_DIR (default bench/configs), OFFLINE=1, KOSABI_DAEMON_JVMARGS (default: daemon.jvmargs, as bench/bench2.sh).
# Also writes <out.json>.tasks.tsv: every task of the build with its outcome (bench/timing.init.gradle).
set -u
CFG=${1:?config}; OUT=$(cd "$(dirname "${2:?out.json}")" && pwd -P)/$(basename "$2")
HERE=$(cd "$(dirname "$0")" && pwd -P); ROOT=$(cd "$HERE/../../.." && pwd -P)
CFG_DIR=${CFG_DIR:-$HERE/bench/configs}
OFFLINE_ARG=; [ "${OFFLINE:-0}" = 1 ] && OFFLINE_ARG=--offline
JVMARGS="-Dorg.gradle.jvmargs=${KOSABI_DAEMON_JVMARGS:-$(cat "$HERE/daemon.jvmargs")}"
export KOSABI_REUSE=false
v=$(sed "s#@KIT@#$HERE#g" "$CFG_DIR/$CFG")
case $v in
  '!'*) A=${v#!} ;;
  *) A="-I $HERE/kosabi.init.gradle -Pkosabi.pluginJars=${KOSABI_PLUGIN_JARS:?} -Pkosabi.pluginDir=${KOSABI_JARS:?} -Pkosabi.javaAbi=stripped $v" ;;
esac
cd "$ROOT" || exit 1
./gradlew $OFFLINE_ARG "$JVMARGS" -q clean ${GRADLE_ARGS:-} > /dev/null 2>&1
rm -f "$OUT.tasks.tsv"
TASK_TIMES="$OUT.tasks.tsv" ./gradlew $OFFLINE_ARG "$JVMARGS" -I "$HERE/bench/timing.init.gradle" $A :kotlin-compiler:dist ${GRADLE_ARGS:-} > "$OUT.log" 2>&1
rc=$?
echo "build exit code $rc"
[ $rc = 0 ] || exit $rc
python3 "$HERE/class_hashes.py" "$ROOT" "$OUT"
