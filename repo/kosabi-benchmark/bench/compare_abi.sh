#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# compare_abi.sh <generated-build-dir> <log-file> [Gradle arguments...]: CompareABI for every module.
#
# Starts from `clean` (a task skipped after an upstream failure must not leave a stale report), builds
# every Kosabi ABI, compiles the real classes with JetBrains' jvm-abi-gen (-Pkosabi.classAbi=true) and
# compares the two ABIs per module with CompareABI (compareAbi.jar in kosabi.pluginDir). Pass the
# configuration's own arguments, for example -Pkosabi.enabled=true -Pkosabi.modesFile=kosabi-modes.chained.properties.
set -u
DIR=${1:?generated build dir}; LOG=${2:?log file}; shift 2
HERE=$(cd "$(dirname "$0")" && pwd)
G=${GRADLE:-gradle}
LOG=$(cd "$(dirname "$LOG")" && pwd)/$(basename "$LOG")
cd "$DIR" || exit 1
$G -q clean "$@" >/dev/null 2>&1
KOSABI_REUSE=false $G kosabiAbi kosabiCompareAbi -Pkosabi.classAbi=true --continue -q "$@" > "$LOG" 2>&1
echo "gradle exit code $?"
python3 "$HERE/abi_report.py" . "$LOG" > "$LOG.report"; rc=$?
# Keep each module's CompareABI output: a later `clean` deletes build/kosabi/compare.txt.
rm -rf "$LOG.compare" && mkdir -p "$LOG.compare"
find . -path '*/build/kosabi/compare.txt' | while read -r f; do
  m=${f#./}; m=${m%/build/kosabi/compare.txt}; cp "$f" "$LOG.compare/${m//\//_}.txt"
done
tail -1 "$LOG.report"
exit $rc
