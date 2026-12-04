#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# bench.sh <tag> <blocks> <runs> <config>...: interleaved clean builds of `:kotlin-compiler:dist` in the
# repository's own build. A config is `stock`, `chained` or `flat`. Per block and config: stop the
# daemons, one warm-up clean build (not reported), then <runs> timed clean builds. The configuration
# cache is reused between the timed builds (the timing file path stays the same).
#
# Environment:
#   KOSABI_PLUGIN_JARS  the Kosabi Gradle plugin jar and its runtime dependencies (path list)
#   KOSABI_JARS         directory with stubsgen_k2.jar and k2-jvm-abi-gen.jar
#   BENCH_OUT           output directory (default ./bench-out)
#   GRADLE_ARGS         extra arguments for every build, e.g. -x for tasks the machine cannot run
# Writes runs_<tag>.tsv, times_<id>.tsv and graph_cfg_<config>.tsv in the format of ../bench, so
# ../bench/summarize.py, timeline.py and charts.py read them.
set -u
TAG=${1:?tag}; BLOCKS=${2:?blocks}; RUNS=${3:?runs}; shift 3
HERE=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$HERE/../../.." && pwd); BENCH=$HERE/../bench
OUT=$(mkdir -p "${BENCH_OUT:-bench-out}" && cd "${BENCH_OUT:-bench-out}" && pwd)
export KOSABI_REUSE=false TASK_TIMES=$OUT/cur_times.tsv
cd "$ROOT" || exit 1
args() {
  local k="-I $HERE/kosabi.init.gradle -Pkosabi.pluginJars=${KOSABI_PLUGIN_JARS:?} -Pkosabi.pluginDir=${KOSABI_JARS:?} -Pkosabi.javaAbi=stripped"
  case $1 in
    stock) echo "-Pkosabi.enabled=false" ;;
    chained) echo "$k -Pkosabi.modesFile=$HERE/kosabi-modes.chained.properties" ;;
    flat) echo "$k $(grep -v '^#' "$HERE/kosabi.properties" | grep . | sed 's/^/-P/' | tr '\n' ' ')" ;;
    *) echo "unknown config $1" >&2; exit 2 ;;
  esac
}
echo "# $(date -u +%FT%TZ) cores=$(nproc) tag=$TAG runs=$RUNS blocks=$BLOCKS" >> "$OUT/runs_$TAG.tsv"
for c in "$@"; do
  TASK_GRAPH="$OUT/graph_cfg_$c.tsv" ./gradlew --offline -q -m -I "$BENCH/graph.init.gradle" $(args "$c") \
    :kotlin-compiler:dist ${GRADLE_ARGS:-} > /dev/null 2>&1
done
for b in $(seq 1 "$BLOCKS"); do
  for c in "$@"; do
    A=$(args "$c")
    ./gradlew --stop > /dev/null 2>&1
    for r in $(seq 0 "$RUNS"); do
      ./gradlew --offline -q clean ${GRADLE_ARGS:-} > /dev/null 2>&1
      rm -f "$TASK_TIMES"
      c0=$(date +%s%3N)
      ./gradlew --offline --no-build-cache -I "$BENCH/timing.init.gradle" $A :kotlin-compiler:dist ${GRADLE_ARGS:-} \
        > "$OUT/log_${c}_${b}_$r.txt" 2>&1
      rc=$?; c1=$(date +%s%3N)
      id="${c}_${b}_$r"; kind=timed; [ "$r" = 0 ] && kind=warmup
      cp "$TASK_TIMES" "$OUT/times_$id.tsv" 2>/dev/null
      printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$id" "$c" "$b" "$r" "$rc" "$((c1-c0))" "$c0" "$c1" "$kind" >> "$OUT/runs_$TAG.tsv"
      echo "$id rc=$rc $((c1-c0)) ms"
    done
  done
done
./gradlew --stop > /dev/null 2>&1
echo "bench $TAG done: $OUT/runs_$TAG.tsv"
