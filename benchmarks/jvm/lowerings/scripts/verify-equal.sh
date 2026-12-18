#!/bin/bash
# Usage: verify-equal.sh <work-dir> <skip-mode> <argfile>...
# For every argfile: compiles without skipping and with <skip-mode>, and compares the class files and the IR after lowering
# of the two compilations. Then compiles with <skip-mode> in verification mode, which runs every skipped phase to check
# that it changes nothing and compares the file summary with a fresh scan after every phase.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$1"; mode="$2"; shift 2
status=0
for argfile in "$@"; do
    name="$(basename "$argfile" .args)"
    rm -rf "$work/$name-off" "$work/$name-on"
    BENCH_JVM_OPTS="-Dlowering.bench.out=$work/$name-off -Dkotlin.ir.lowering.dump.after=$work/$name-off.ir" \
        "$here/run-bench.sh" "$argfile" 1 "$work/$name-off.tsv" > "$work/$name-off.log" 2>&1 || { echo "$name: baseline compilation failed"; status=1; continue; }
    BENCH_JVM_OPTS="-Dlowering.bench.out=$work/$name-on -Dkotlin.ir.lowering.dump.after=$work/$name-on.ir" \
        "$here/run-bench.sh" "$argfile" 1 "$work/$name-on.tsv" "kotlin.ir.lowering.skip=$mode" > "$work/$name-on.log" 2>&1 || { echo "$name: compilation with skipping failed"; status=1; continue; }
    "$here/run-bench.sh" "$argfile" 1 "$work/$name-verify.tsv" "kotlin.ir.lowering.skip=$mode,kotlin.ir.lowering.skip.verify=true" > "$work/$name-verify.log" 2>&1 || true
    violations="$(grep -c "SKIP VIOLATION\|STALE SUMMARY\|Exception" "$work/$name-verify.log" || true)"
    skipped="$(awk -F'\t' '$3 ~ /^#skipped/ {s+=$6} END {print s+0}' "$work/$name-on.tsv")"
    classes="$(find "$work/$name-off" -name '*.class' | wc -l | tr -d ' ')"
    if diff -rq "$work/$name-off" "$work/$name-on" > "$work/$name-classes.diff" 2>&1; then classes_equal=yes; else classes_equal=NO; status=1; fi
    if cmp -s "$work/$name-off.ir" "$work/$name-on.ir"; then ir_equal=yes; else ir_equal=NO; status=1; fi
    [ "$violations" = 0 ] || status=1
    echo "$name: skipped phase runs=$skipped violations=$violations class files=$classes identical=$classes_equal lowered IR identical=$ir_equal"
done
exit $status
