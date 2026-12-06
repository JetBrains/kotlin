#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# round.sh <workdir> <reference hashes.json>: one explicit-types round in the repository's own build.
#   1. every module of ../realbuild/kosabi-modes.flat.properties that has a Kosabi ABI builds its draft flat ABI
#      (kosabi.draft=true: warnings instead of errors; kosabi.consume=false: the compiles keep reading
#      classes, so the build's generators still run);
#   2. explicit_types.py --apply writes the types the ABIs could not infer;
#   3. a stock build; gate.py puts back every file whose classes changed or that does not compile.
# Repeat until a round writes nothing. The reference hashes come from ../realbuild/identity.sh stock
# before the first round. Run from the repository root with KOSABI_PLUGIN_JARS and KOSABI_JARS as for
# ../realbuild/bench/bench2.sh, and EXPLICIT_TYPES_CP: the classpath of `gradle installDist` in this directory
# (build/install/kosabi-explicit-types/lib/*).
set -u
OFFLINE_ARG=; [ "${OFFLINE:-0}" = 1 ] && OFFLINE_ARG=--offline  # OFFLINE=1: no network (after one online build)
WORK=$(mkdir -p "${1:?workdir}" && cd "$1" && pwd); REF=${2:?reference hashes}
HERE=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$HERE/../../.." && pwd); RB=$HERE/../realbuild
# Every module with a Kosabi ABI in flat mode (the `class` modules stay class).
MODES=$WORK/kosabi-modes.allflat.properties
sed -E 's/=(chained|flatsi)$/=flat/' "$RB/kosabi-modes.flat.properties" > "$MODES"
cd "$ROOT" || exit 1
./gradlew $OFFLINE_ARG -q -I "$RB/projects.init.gradle" help -Pkosabi.projectsFile="$WORK/projects.tsv" > /dev/null
TASKS=$(python3 - "$WORK/projects.tsv" "$MODES" <<'PY'
import shutil, sys
from pathlib import Path
dirs = dict(l.rstrip("\n").split("\t") for l in open(sys.argv[1]))
mods = [":" + l.split("=")[0].replace("\\:", ":") for l in open(sys.argv[2]) if l.strip().endswith("=flat")]
mods = [m for m in mods if m in dirs and m != ":compiler:arguments" and not m.startswith(":dependencies:")]
for m in mods:  # a restored or up-to-date ABI task writes no log
    shutil.rmtree(Path(dirs[m]) / "build/kosabi", ignore_errors=True)
print(" ".join(m + ":kosabiAbi" for m in mods))
PY
)
KOSABI_REUSE=false ./gradlew $OFFLINE_ARG --no-build-cache --continue -I "$RB/kosabi.init.gradle" \
  -Pkosabi.pluginJars="${KOSABI_PLUGIN_JARS:?}" -Pkosabi.pluginDir="${KOSABI_JARS:?}" -Pkosabi.modesFile="$MODES" \
  -Pkosabi.draft=true -Pkosabi.consume=false -Pkosabi.javaAbi=stripped $TASKS ${GRADLE_ARGS:-} > "$WORK/draft.log" 2>&1
(cd "$WORK" && python3 "$HERE/explicit_types.py" "$WORK/projects.tsv" "$MODES" "${EXPLICIT_TYPES_CP:?}" --apply)
./gradlew $OFFLINE_ARG --no-build-cache --continue :kotlin-compiler:dist ${GRADLE_ARGS:-} > "$WORK/stock.log" 2>&1
python3 "$RB/class_hashes.py" "$ROOT" "$WORK/hashes.json"
(cd "$WORK" && python3 "$HERE/gate.py" "$ROOT" "$WORK/stock.log" "$REF" "$WORK/hashes.json")
