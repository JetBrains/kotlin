#!/usr/bin/env bash
# bench2.sh <tag> <blocks> <runs> <config>...: clean :kotlin-compiler:dist builds of the repository in the
# current directory, interleaved by block; per block and config: a fresh daemon, one warm-up build, <runs>
# timed builds. A config is a file in $CFG_DIR whose one line holds the Gradle arguments; a line starting
# with `!` is a build without the Kosabi init script. Writes to $OUT: runs_<tag>.tsv (id, config, block,
# run, exit code, wall ms, start, end, kind, cgroup CPU µs used during the build), times_<id>.tsv (task
# start/end/outcome), graph_cfg_<config>.tsv (the task graph), log_<id>.txt.
# A config line may use @KIT@ for the kit's realbuild directory. realbuild/bench/configs holds the measured ones.
# Env: CFG_DIR, OUT, KIT (the kit's realbuild directory), KOSABI_PLUGIN_JARS, KOSABI_JARS, GRADLE_ARGS (e.g. the excludes),
#      STANDINS_<config> (optional: a stand-in dir copied to ./kosabi-standins before that config's block).
set -u
TAG=${1:?tag}; BLOCKS=${2:?blocks}; RUNS=${3:?runs}; shift 3
: "${CFG_DIR:?}" "${OUT:?}" "${KIT:?}"
mkdir -p "$OUT"
export KOSABI_REUSE=false TASK_TIMES=$OUT/cur_times.tsv
TIMING=$KIT/bench/timing.init.gradle; GRAPH=$KIT/bench/graph.init.gradle
args() {
  local v; v=$(sed "s#@KIT@#$KIT#g" "$CFG_DIR/$1")
  case $v in
    '!'*) echo "${v#!}" ;;
    *) echo "-I $KIT/kosabi.init.gradle -Pkosabi.pluginJars=${KOSABI_PLUGIN_JARS:?} -Pkosabi.pluginDir=${KOSABI_JARS:?} -Pkosabi.javaAbi=stripped $v" ;;
  esac
}
standins() {
  local var="STANDINS_${1//[^A-Za-z0-9_]/_}"
  if [ -n "${!var:-}" ]; then rm -rf kosabi-standins && cp -r "${!var}" kosabi-standins; fi
}
cpu() { awk '/^usage_usec/{print $2}' /sys/fs/cgroup/cpu.stat; }
echo "# $(date -u +%FT%TZ) cores=$(nproc) tag=$TAG runs=$RUNS blocks=$BLOCKS base=$(git rev-parse --short HEAD)" >> "$OUT/runs_$TAG.tsv"
for c in "$@"; do
  case $(cat "$CFG_DIR/$c") in '!'*) ;; *) "$KIT/check_standins.py" "$PWD" > /dev/null || { "$KIT/check_standins.py" "$PWD"; exit 1; } ;; esac
done
for c in "$@"; do
  standins "$c"
  TASK_GRAPH="$OUT/graph_cfg_$c.tsv" ./gradlew --offline -q -m -I "$GRAPH" $(args "$c") \
    :kotlin-compiler:dist ${GRADLE_ARGS:-} > /dev/null 2>&1
done
for b in $(seq 1 "$BLOCKS"); do
  for c in "$@"; do
    A=$(args "$c"); standins "$c"
    ./gradlew --stop > /dev/null 2>&1
    for r in $(seq 0 "$RUNS"); do
      ./gradlew --offline -q clean ${GRADLE_ARGS:-} > /dev/null 2>&1
      rm -f "$TASK_TIMES"
      u0=$(cpu); c0=$(date +%s%3N)
      ./gradlew --offline -I "$TIMING" $A :kotlin-compiler:dist ${GRADLE_ARGS:-} > "$OUT/log_${c}_${b}_$r.txt" 2>&1
      rc=$?; c1=$(date +%s%3N); u1=$(cpu)
      id="${c}_${b}_$r"; kind=timed; [ "$r" = 0 ] && kind=warmup
      cp "$TASK_TIMES" "$OUT/times_$id.tsv" 2>/dev/null
      printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$id" "$c" "$b" "$r" "$rc" "$((c1-c0))" "$c0" "$c1" "$kind" "$((u1-u0))" >> "$OUT/runs_$TAG.tsv"
      echo "$id rc=$rc $((c1-c0)) ms cpu=$(((u1-u0)/1000000)) s"
    done
  done
done
./gradlew --stop > /dev/null 2>&1
echo "bench $TAG done: $OUT/runs_$TAG.tsv"
