#!/bin/bash
# Usage: verify-mode.sh <work-dir> <mode> <argfile>...
# For every argfile: compiles without and with <mode>, a comma-separated list of system properties such as
# kotlin.bir.lowering=true, and compares the class files and the IR after lowering of the two compilations.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$1"; mode="$2"; shift 2
mkdir -p "$work/base" "$work/mode"
status=0
for argfile in "$@"; do
    name="$(basename "$argfile" .args)"
    if [ ! -d "$work/base/$name" ]; then
        BENCH_JVM_OPTS="-Dlowering.bench.out=$work/base/$name -Dkotlin.ir.lowering.dump.after=$work/base/$name.ir" \
            "$here/run-bench.sh" "$argfile" 1 "$work/base/$name.tsv" > "$work/base/$name.log" 2>&1 || { echo "$name: baseline compilation failed"; status=1; continue; }
    fi
    rm -rf "$work/mode/$name"
    BENCH_JVM_OPTS="-Dlowering.bench.out=$work/mode/$name -Dkotlin.ir.lowering.dump.after=$work/mode/$name.ir" \
        "$here/run-bench.sh" "$argfile" 1 "$work/mode/$name.tsv" "$mode" > "$work/mode/$name.log" 2>&1 || { echo "$name: compilation with $mode failed"; status=1; continue; }
    classes="$(find "$work/base/$name" -name '*.class' | wc -l | tr -d ' ')"
    if diff -rq "$work/base/$name" "$work/mode/$name" > "$work/mode/$name.classes.diff" 2>&1; then classes_equal=yes; else classes_equal=NO; status=1; fi
    if cmp -s "$work/base/$name.ir" "$work/mode/$name.ir"; then ir_equal=yes; else ir_equal=NO; status=1; fi
    fallbacks="$(awk -F'\t' '$3 == "#bir unsupported files" {print $6}' "$work/mode/$name.tsv")"
    echo "$name [$mode]: class files=$classes identical=$classes_equal lowered IR identical=$ir_equal files not lowered on BIR=${fallbacks:-0}"
done
exit $status
