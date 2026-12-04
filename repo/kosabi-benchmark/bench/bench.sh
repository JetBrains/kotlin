#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# bench.sh <tag> <runs-per-block> <blocks-file>: interleaved clean-build benchmark of generated builds.
#
# Each line of <blocks-file> is one block: name<TAB>generated-build-dir<TAB>daemon-heap<TAB>extra Gradle arguments
# ('#' starts a comment). List the configurations several times (A B C A B C) to interleave them.
# Per block: stop the Gradle daemons, one warm-up clean build (not reported), then <runs> timed clean
# builds with the warm daemons and the configuration cache. A clean build is `clean`, then
# `compileKotlin compileJava` for every module. Kosabi ABI reuse across builds is off (KOSABI_REUSE=false).
#
# Output in $BENCH_OUT (default ./bench-out): runs_<tag>.tsv (id, config, block, run, exit code, wall ms,
# start ms, end ms, warmup|timed), per run the task times (times_<id>.tsv), and per config the task graph
# (graph_cfg_<config>.tsv, from a dry run).
# summarize.py, timeline.py and charts.py read these files.
#
# Environment: GRADLE (default: gradle), BENCH_OUT, BENCH_JVMARGS (JVM arguments of the Gradle daemon
# besides the heap).
set -u
TAG=${1:?tag}; RUNS=${2:?runs per block}; BLOCKS=${3:?blocks file}
HERE=$(cd "$(dirname "$0")" && pwd)
G=${GRADLE:-gradle}
OUT=$(mkdir -p "${BENCH_OUT:-bench-out}" && cd "${BENCH_OUT:-bench-out}" && pwd)
BASE_JVMARGS=${BENCH_JVMARGS:--XX:CompressedClassSpaceSize=3g -XX:ReservedCodeCacheSize=1g -XX:+UseParallelGC}
export KOSABI_REUSE=false
# Fixed paths: an environment value that changes per run would miss the configuration cache.
export TASK_TIMES=$OUT/cur_times.tsv TASK_GRAPH=$OUT/cur_graph.tsv
echo "# $(date -u +%FT%TZ) cores=$(nproc) tag=$TAG runs=$RUNS blocks=$BLOCKS gradle=$($G --version 2>/dev/null | awk '/^Gradle /{print $2}')" >> "$OUT/runs_$TAG.tsv"
blk=0
while IFS=$'\t' read -u 3 -r name dir heap extra; do
  [ -z "${name:-}" ] || [ "${name:0:1}" = "#" ] && continue
  blk=$((blk+1))
  dir=$(cd "${dir:?}" && pwd) || exit 1
  J="-Dorg.gradle.jvmargs=$heap $BASE_JVMARGS"
  echo "== block $blk: $name dir=$dir heap=[$heap] args=[$extra]"
  (cd "$dir" && $G --stop -q >/dev/null 2>&1)
  # The task graph: a configuration-cache hit does not run taskGraph.whenReady, so take it from a dry run.
  # shellcheck disable=SC2086
  (cd "$dir" && TASK_GRAPH="$OUT/graph_cfg_$name.tsv" $G -q -m -I "$HERE/graph.init.gradle" compileKotlin compileJava \
      --no-configuration-cache "$J" $extra </dev/null >/dev/null 2>&1) || echo "dry run for the task graph failed"
  for r in $(seq 0 "$RUNS"); do
    # shellcheck disable=SC2086
    (cd "$dir" && $G -q clean --configuration-cache "$J" $extra </dev/null >/dev/null 2>&1)
    id=${TAG}_${name}_b${blk}_r$r
    rm -f "$TASK_TIMES" "$TASK_GRAPH"
    c0=$(date +%s%3N)
    # shellcheck disable=SC2086
    (cd "$dir" && $G -I "$HERE/timing.init.gradle" -I "$HERE/graph.init.gradle" compileKotlin compileJava \
        --configuration-cache "$J" $extra </dev/null > "$OUT/$id.log" 2>&1)
    rc=$?; c1=$(date +%s%3N)
    cp "$TASK_TIMES" "$OUT/times_$id.tsv" 2>/dev/null; cp "$TASK_GRAPH" "$OUT/graph_$id.tsv" 2>/dev/null
    [ "$r" -eq 0 ] && kind=warmup || kind=timed
    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$id" "$name" "$blk" "$r" "$rc" "$((c1-c0))" "$c0" "$c1" "$kind" >> "$OUT/runs_$TAG.tsv"
    echo "$id rc=$rc wall=$((c1-c0))ms $kind $(grep -o 'Configuration cache entry [a-z]*' "$OUT/$id.log" | head -1)"
  done
done 3< "$BLOCKS"
echo "bench $TAG done: $OUT/runs_$TAG.tsv"
