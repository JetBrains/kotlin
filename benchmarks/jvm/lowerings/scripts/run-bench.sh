#!/bin/bash
# Usage: run-bench.sh <argfile> <iterations> <output.tsv> [<mode>...]
# Extra JVM options are taken from BENCH_JVM_OPTS.
# No lowering is skipped unless a mode or KOTLIN_IR_LOWERING_SKIP switches skipping on.
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
java_home="${BENCH_JAVA_HOME:-$HOME/Library/Java/JavaVirtualMachines/jbr-21.0.8/Contents/Home}"
export KOTLIN_IR_LOWERING_SKIP="${KOTLIN_IR_LOWERING_SKIP:-off}"
# shellcheck disable=SC2086
exec "$java_home/bin/java" -Xmx16g -Xms16g -Xmn12g -XX:+UseParallelGC -XX:ReservedCodeCacheSize=1g -Dkotlin.ir.lowering.profile=true ${BENCH_JVM_OPTS:-} \
    -cp "$(cat "$here/build/bench-classpath.txt")" \
    org.jetbrains.kotlin.benchmarks.jvm.lowerings.LoweringBenchmarkKt "$@"
